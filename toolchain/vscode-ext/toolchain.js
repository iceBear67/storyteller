const crypto = require("crypto");
const fs = require("fs");
const path = require("path");

const DEFAULT_API_BASE = "https://api.github.com";
const DEFAULT_REPO = "iceBear67/storyteller";
const CHECKSUMS_ASSET = "checksums.txt";
const USER_AGENT = "storyteller-dialog-lsp";

const PLATFORM_MAP = {
  linux: "linux",
  darwin: "darwin",
  win32: "windows",
};

const ARCH_MAP = {
  x64: "amd64",
  arm64: "arm64",
};

function assetNameForPlatform(platform = process.platform, arch = process.arch) {
  const goos = PLATFORM_MAP[platform];
  const goarch = ARCH_MAP[arch];
  if (!goos || !goarch) {
    throw new Error(`unsupported platform for stc toolchain: ${platform}/${arch}`);
  }
  return goos === "windows" ? `stc-windows-${goarch}.exe` : `stc-${goos}-${goarch}`;
}

function binaryNameForPlatform(platform = process.platform) {
  return platform === "win32" ? "stc.exe" : "stc";
}

function sanitizeTag(tag) {
  if (
    typeof tag !== "string" ||
    tag.length === 0 ||
    tag === "." ||
    tag === ".." ||
    tag.includes("/") ||
    tag.includes("\\")
  ) {
    throw new Error(`invalid release tag: ${String(tag)}`);
  }
  return tag;
}

function parseChecksums(text) {
  const map = new Map();
  for (const rawLine of text.split(/\r?\n/)) {
    const line = rawLine.trim();
    if (line === "") {
      continue;
    }
    const match = /^([0-9a-fA-F]{64})\s+\*?(.+)$/.exec(line);
    if (!match) {
      continue;
    }
    map.set(match[2].trim(), match[1].toLowerCase());
  }
  return map;
}

function selectReleaseAsset(releases, assetName) {
  if (!Array.isArray(releases)) {
    throw new Error("unexpected GitHub releases response");
  }
  for (const release of releases) {
    if (!release || release.draft || release.prerelease || !Array.isArray(release.assets)) {
      continue;
    }
    const asset = release.assets.find((item) => item && item.name === assetName);
    const checksums = release.assets.find((item) => item && item.name === CHECKSUMS_ASSET);
    if (asset && checksums && asset.browser_download_url && checksums.browser_download_url) {
      return {
        tag: sanitizeTag(release.tag_name),
        assetName,
        downloadUrl: asset.browser_download_url,
        checksumsUrl: checksums.browser_download_url,
      };
    }
  }
  throw new Error(`no GitHub release found containing ${assetName} and ${CHECKSUMS_ASSET}`);
}

function isExecutableFile(candidate, platform) {
  let info;
  try {
    info = fs.statSync(candidate);
  } catch {
    return false;
  }
  if (!info.isFile()) {
    return false;
  }
  if (platform !== "win32") {
    try {
      fs.accessSync(candidate, fs.constants.X_OK);
    } catch {
      return false;
    }
  }
  return true;
}

function sha256File(filePath) {
  const hash = crypto.createHash("sha256");
  hash.update(fs.readFileSync(filePath));
  return hash.digest("hex");
}

function formatHttpError(response, context) {
  if (response.status === 403 || response.status === 429) {
    return new Error(`${context} failed with HTTP ${response.status} (GitHub API rate limit exceeded)`);
  }
  return new Error(`${context} failed with HTTP ${response.status}`);
}

class ToolchainManager {
  constructor(options) {
    if (!options || typeof options.storageDir !== "string" || options.storageDir === "") {
      throw new Error("storageDir is required");
    }
    this.storageDir = options.storageDir;
    this.toolchainDir = path.join(options.storageDir, "toolchain");
    this.manifestPath = path.join(this.toolchainDir, "installed.json");
    this.repo = options.repo ?? DEFAULT_REPO;
    this.apiBase = (options.apiBase ?? DEFAULT_API_BASE).replace(/\/+$/, "");
    this.platform = options.platform ?? process.platform;
    this.arch = options.arch ?? process.arch;
    this.fetchImpl = options.fetchImpl ?? globalThis.fetch;
    this.log = options.log ?? (() => {});
    this.pendingDownload = undefined;
  }

  getInstalled() {
    let raw;
    try {
      raw = fs.readFileSync(this.manifestPath, "utf8");
    } catch (error) {
      if (error && error.code === "ENOENT") {
        return undefined;
      }
      throw error;
    }
    let parsed;
    try {
      parsed = JSON.parse(raw);
    } catch {
      this.log(`ignoring corrupt toolchain manifest at ${this.manifestPath}`);
      return undefined;
    }
    if (
      !parsed ||
      typeof parsed.tag !== "string" ||
      typeof parsed.asset !== "string" ||
      typeof parsed.sha256 !== "string" ||
      typeof parsed.binaryPath !== "string"
    ) {
      return undefined;
    }
    if (!isExecutableFile(parsed.binaryPath, this.platform)) {
      this.log(`managed stc binary is missing or not executable: ${parsed.binaryPath}`);
      return undefined;
    }
    return parsed;
  }

  getInstalledPath() {
    return this.getInstalled()?.binaryPath;
  }

  async fetchLatestReleaseInfo(signal) {
    const assetName = assetNameForPlatform(this.platform, this.arch);
    const url = `${this.apiBase}/repos/${this.repo}/releases?per_page=30`;
    const response = await this.fetchImpl(url, {
      headers: {
        Accept: "application/vnd.github+json",
        "User-Agent": USER_AGENT,
      },
      signal,
    });
    if (!response.ok) {
      throw formatHttpError(response, "fetching GitHub releases");
    }
    const releases = await response.json();
    return selectReleaseAsset(releases, assetName);
  }

  downloadLatest(options = {}) {
    if (this.pendingDownload) {
      return this.pendingDownload;
    }
    const task = this._downloadLatest(options).finally(() => {
      if (this.pendingDownload === task) {
        this.pendingDownload = undefined;
      }
    });
    this.pendingDownload = task;
    return task;
  }

  async _downloadLatest({ signal, onProgress } = {}) {
    onProgress?.("Checking latest stc release...");
    const release = await this.fetchLatestReleaseInfo(signal);
    const installed = this.getInstalled();
    if (
      installed &&
      installed.tag === release.tag &&
      installed.asset === release.assetName &&
      sha256File(installed.binaryPath) === installed.sha256
    ) {
      return {
        tag: installed.tag,
        binaryPath: installed.binaryPath,
        alreadyInstalled: true,
      };
    }

    onProgress?.(`Fetching checksums for ${release.tag}...`);
    const checksumResponse = await this.fetchImpl(release.checksumsUrl, {
      headers: { "User-Agent": USER_AGENT },
      signal,
    });
    if (!checksumResponse.ok) {
      throw formatHttpError(checksumResponse, `downloading ${CHECKSUMS_ASSET}`);
    }
    const checksums = parseChecksums(await checksumResponse.text());
    const expectedSha256 = checksums.get(release.assetName);
    if (!expectedSha256) {
      throw new Error(`checksum for ${release.assetName} not found in ${CHECKSUMS_ASSET}`);
    }

    const versionDir = path.join(this.toolchainDir, release.tag);
    fs.mkdirSync(versionDir, { recursive: true });
    const binaryName = binaryNameForPlatform(this.platform);
    const finalPath = path.join(versionDir, binaryName);
    const tempPath = path.join(versionDir, `.${binaryName}.${process.pid}.${Date.now()}.tmp`);

    onProgress?.(`Downloading ${release.assetName} (${release.tag})...`);
    try {
      const actualSha256 = await this._downloadAndHash(release.downloadUrl, tempPath, signal, onProgress);
      if (actualSha256 !== expectedSha256) {
        throw new Error(
          `SHA-256 mismatch for ${release.assetName}: expected ${expectedSha256}, got ${actualSha256}`,
        );
      }
      if (this.platform !== "win32") {
        fs.chmodSync(tempPath, 0o755);
      }
      fs.renameSync(tempPath, finalPath);
    } catch (error) {
      fs.rmSync(tempPath, { force: true });
      throw error;
    }

    const manifest = {
      tag: release.tag,
      asset: release.assetName,
      sha256: expectedSha256,
      binaryPath: finalPath,
    };
    const tempManifest = `${this.manifestPath}.${process.pid}.${Date.now()}.tmp`;
    fs.writeFileSync(tempManifest, `${JSON.stringify(manifest, null, 2)}\n`);
    fs.renameSync(tempManifest, this.manifestPath);
    this.log(`installed stc ${release.tag} to ${finalPath}`);

    return {
      tag: release.tag,
      binaryPath: finalPath,
      alreadyInstalled: false,
    };
  }

  async _downloadAndHash(url, destinationPath, signal, onProgress) {
    const response = await this.fetchImpl(url, {
      headers: { "User-Agent": USER_AGENT },
      signal,
    });
    if (!response.ok) {
      throw formatHttpError(response, "downloading stc binary");
    }
    if (!response.body) {
      throw new Error("empty response body while downloading stc binary");
    }

    const totalBytes = Number(response.headers.get("content-length") || 0);
    const hash = crypto.createHash("sha256");
    const writer = fs.createWriteStream(destinationPath);
    let receivedBytes = 0;
    let lastReportedPercent = 0;

    try {
      for await (const chunk of response.body) {
        const buffer = Buffer.from(chunk);
        hash.update(buffer);
        receivedBytes += buffer.length;
        if (!writer.write(buffer)) {
          await new Promise((resolve, reject) => {
            writer.once("drain", resolve);
            writer.once("error", reject);
          });
        }
        if (totalBytes > 0 && onProgress) {
          const percent = Math.min(100, Math.floor((receivedBytes / totalBytes) * 100));
          const increment = percent - lastReportedPercent;
          if (increment > 0) {
            lastReportedPercent = percent;
            onProgress(undefined, increment);
          }
        }
      }
      await new Promise((resolve, reject) => {
        writer.end((error) => (error ? reject(error) : resolve()));
      });
    } catch (error) {
      writer.destroy();
      throw error;
    }

    return hash.digest("hex");
  }
}

module.exports = {
  DEFAULT_API_BASE,
  DEFAULT_REPO,
  CHECKSUMS_ASSET,
  ToolchainManager,
  assetNameForPlatform,
  binaryNameForPlatform,
  parseChecksums,
  selectReleaseAsset,
};
