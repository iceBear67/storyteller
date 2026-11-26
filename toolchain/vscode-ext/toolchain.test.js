const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("crypto");
const fs = require("fs");
const http = require("http");
const os = require("os");
const path = require("path");
const {
  ToolchainManager,
  assetNameForPlatform,
  parseChecksums,
  selectReleaseAsset,
} = require("./toolchain");

function tempDir(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "stc-toolchain-"));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  return dir;
}

function sha256(content) {
  return crypto.createHash("sha256").update(content).digest("hex");
}

function startServer(t, handler) {
  return new Promise((resolve, reject) => {
    const server = http.createServer(handler);
    server.listen(0, "127.0.0.1", () => {
      const address = server.address();
      t.after(() => new Promise((done) => server.close(done)));
      resolve(`http://127.0.0.1:${address.port}`);
    });
    server.on("error", reject);
  });
}

test("maps supported platforms and architectures to asset names", () => {
  assert.equal(assetNameForPlatform("linux", "x64"), "stc-linux-amd64");
  assert.equal(assetNameForPlatform("linux", "arm64"), "stc-linux-arm64");
  assert.equal(assetNameForPlatform("darwin", "x64"), "stc-darwin-amd64");
  assert.equal(assetNameForPlatform("darwin", "arm64"), "stc-darwin-arm64");
  assert.equal(assetNameForPlatform("win32", "x64"), "stc-windows-amd64.exe");
  assert.equal(assetNameForPlatform("win32", "arm64"), "stc-windows-arm64.exe");
  assert.throws(() => assetNameForPlatform("freebsd", "x64"), /unsupported platform/);
  assert.throws(() => assetNameForPlatform("linux", "ia32"), /unsupported platform/);
});

test("parses sha256sum checksum files", () => {
  const digestA = "a".repeat(64);
  const digestB = "b".repeat(64);
  const map = parseChecksums(`${digestA}  stc-linux-amd64\n${digestB} *stc-windows-amd64.exe\n\n`);
  assert.equal(map.get("stc-linux-amd64"), digestA);
  assert.equal(map.get("stc-windows-amd64.exe"), digestB);
});

test("skips drafts, prereleases, and releases without stc assets", () => {
  const selected = selectReleaseAsset(
    [
      {
        tag_name: "v1.0.0",
        draft: false,
        prerelease: false,
        assets: [{ name: "storyteller-1.0.0.jar", browser_download_url: "https://example/mod.jar" }],
      },
      {
        tag_name: "toolchain-v0.3.0-rc1",
        draft: false,
        prerelease: true,
        assets: [
          { name: "stc-linux-amd64", browser_download_url: "https://example/pre" },
          { name: "checksums.txt", browser_download_url: "https://example/pre-sum" },
        ],
      },
      {
        tag_name: "toolchain-v0.2.0",
        draft: false,
        prerelease: false,
        assets: [
          { name: "stc-linux-amd64", browser_download_url: "https://example/bin" },
          { name: "checksums.txt", browser_download_url: "https://example/sum" },
        ],
      },
    ],
    "stc-linux-amd64",
  );
  assert.deepEqual(selected, {
    tag: "toolchain-v0.2.0",
    assetName: "stc-linux-amd64",
    downloadUrl: "https://example/bin",
    checksumsUrl: "https://example/sum",
  });
});

test("downloads, verifies checksum, installs, and reuses managed binary", async (t) => {
  const storageDir = tempDir(t);
  const payload = Buffer.from("#!/bin/sh\necho stc\n");
  const digest = sha256(payload);
  let binaryHits = 0;

  let baseUrl;
  baseUrl = await startServer(t, (req, res) => {
    if (req.url === "/repos/iceBear67/storyteller/releases?per_page=30") {
      res.writeHead(200, { "Content-Type": "application/json" });
      res.end(
        JSON.stringify([
          {
            tag_name: "v1.0.0",
            draft: false,
            prerelease: false,
            assets: [{ name: "storyteller.jar", browser_download_url: `${baseUrl}/mod.jar` }],
          },
          {
            tag_name: "toolchain-v0.2.0",
            draft: false,
            prerelease: false,
            assets: [
              { name: "stc-linux-amd64", browser_download_url: `${baseUrl}/downloads/stc-linux-amd64` },
              { name: "checksums.txt", browser_download_url: `${baseUrl}/downloads/checksums.txt` },
            ],
          },
        ]),
      );
      return;
    }
    if (req.url === "/downloads/checksums.txt") {
      res.writeHead(200, { "Content-Type": "text/plain" });
      res.end(`${digest}  stc-linux-amd64\n`);
      return;
    }
    if (req.url === "/downloads/stc-linux-amd64") {
      binaryHits += 1;
      res.writeHead(200, { "Content-Length": String(payload.length) });
      res.end(payload);
      return;
    }
    res.writeHead(404);
    res.end();
  });

  const manager = new ToolchainManager({
    storageDir,
    apiBase: baseUrl,
    platform: "linux",
    arch: "x64",
  });

  assert.equal(manager.getInstalledPath(), undefined);
  const first = await manager.downloadLatest();
  assert.equal(first.tag, "toolchain-v0.2.0");
  assert.equal(first.alreadyInstalled, false);
  assert.equal(manager.getInstalledPath(), first.binaryPath);
  assert.deepEqual(fs.readFileSync(first.binaryPath), payload);
  assert.equal(binaryHits, 1);

  const second = await manager.downloadLatest();
  assert.equal(second.alreadyInstalled, true);
  assert.equal(second.binaryPath, first.binaryPath);
  assert.equal(binaryHits, 1);
});

test("rejects checksum mismatch and cleans up temporary file", async (t) => {
  const storageDir = tempDir(t);
  const payload = Buffer.from("corrupted binary");
  let baseUrl;
  baseUrl = await startServer(t, (req, res) => {
    if (req.url === "/repos/iceBear67/storyteller/releases?per_page=30") {
      res.writeHead(200, { "Content-Type": "application/json" });
      res.end(
        JSON.stringify([
          {
            tag_name: "toolchain-v0.2.0",
            draft: false,
            prerelease: false,
            assets: [
              { name: "stc-linux-amd64", browser_download_url: `${baseUrl}/bin` },
              { name: "checksums.txt", browser_download_url: `${baseUrl}/sum` },
            ],
          },
        ]),
      );
      return;
    }
    if (req.url === "/sum") {
      res.writeHead(200);
      res.end(`${"0".repeat(64)}  stc-linux-amd64\n`);
      return;
    }
    if (req.url === "/bin") {
      res.writeHead(200);
      res.end(payload);
      return;
    }
    res.writeHead(404);
    res.end();
  });

  const manager = new ToolchainManager({
    storageDir,
    apiBase: baseUrl,
    platform: "linux",
    arch: "x64",
  });

  await assert.rejects(() => manager.downloadLatest(), /SHA-256 mismatch/);
  assert.equal(manager.getInstalledPath(), undefined);
  const versionDir = path.join(storageDir, "toolchain", "toolchain-v0.2.0");
  assert.deepEqual(fs.readdirSync(versionDir), []);
});

test("rejects missing checksum entry", async (t) => {
  const storageDir = tempDir(t);
  let baseUrl;
  baseUrl = await startServer(t, (req, res) => {
    if (req.url === "/repos/iceBear67/storyteller/releases?per_page=30") {
      res.writeHead(200, { "Content-Type": "application/json" });
      res.end(
        JSON.stringify([
          {
            tag_name: "toolchain-v0.2.0",
            draft: false,
            prerelease: false,
            assets: [
              { name: "stc-linux-amd64", browser_download_url: `${baseUrl}/bin` },
              { name: "checksums.txt", browser_download_url: `${baseUrl}/sum` },
            ],
          },
        ]),
      );
      return;
    }
    if (req.url === "/sum") {
      res.writeHead(200);
      res.end(`${"a".repeat(64)}  stc-darwin-arm64\n`);
      return;
    }
    res.writeHead(404);
    res.end();
  });

  const manager = new ToolchainManager({
    storageDir,
    apiBase: baseUrl,
    platform: "linux",
    arch: "x64",
  });

  await assert.rejects(() => manager.downloadLatest(), /checksum for stc-linux-amd64 not found/);
});

test("deduplicates concurrent downloads", async (t) => {
  const storageDir = tempDir(t);
  const payload = Buffer.from("stc binary");
  const digest = sha256(payload);
  let releaseHits = 0;
  let binaryHits = 0;

  let baseUrl;
  baseUrl = await startServer(t, (req, res) => {
    if (req.url === "/repos/iceBear67/storyteller/releases?per_page=30") {
      releaseHits += 1;
      res.writeHead(200, { "Content-Type": "application/json" });
      res.end(
        JSON.stringify([
          {
            tag_name: "toolchain-v0.2.0",
            draft: false,
            prerelease: false,
            assets: [
              { name: "stc-linux-amd64", browser_download_url: `${baseUrl}/bin` },
              { name: "checksums.txt", browser_download_url: `${baseUrl}/sum` },
            ],
          },
        ]),
      );
      return;
    }
    if (req.url === "/sum") {
      res.writeHead(200);
      res.end(`${digest}  stc-linux-amd64\n`);
      return;
    }
    if (req.url === "/bin") {
      binaryHits += 1;
      setTimeout(() => {
        res.writeHead(200);
        res.end(payload);
      }, 30);
      return;
    }
    res.writeHead(404);
    res.end();
  });

  const manager = new ToolchainManager({
    storageDir,
    apiBase: baseUrl,
    platform: "linux",
    arch: "x64",
  });

  const [a, b] = await Promise.all([manager.downloadLatest(), manager.downloadLatest()]);
  assert.equal(a.binaryPath, b.binaryPath);
  assert.equal(releaseHits, 1);
  assert.equal(binaryHits, 1);
});

test("aborts download when signal is cancelled", async (t) => {
  const storageDir = tempDir(t);
  const controller = new AbortController();
  let baseUrl;
  baseUrl = await startServer(t, (req, res) => {
    if (req.url === "/repos/iceBear67/storyteller/releases?per_page=30") {
      controller.abort();
      res.writeHead(200, { "Content-Type": "application/json" });
      res.end("[]");
      return;
    }
    res.writeHead(404);
    res.end();
  });

  const manager = new ToolchainManager({
    storageDir,
    apiBase: baseUrl,
    platform: "linux",
    arch: "x64",
  });

  await assert.rejects(() => manager.downloadLatest({ signal: controller.signal }), /AbortError|aborted/i);
});
