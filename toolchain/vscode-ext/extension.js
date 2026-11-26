const { spawn } = require("child_process");
const vscode = require("vscode");
const { LanguageClient, State, TransportKind } = require("vscode-languageclient/node");
const { resolveStc } = require("./stcPath");
const { ToolchainManager } = require("./toolchain");
const { ConditionFeatures } = require("./conditions");
const { createWorldBroadcastListener, writeWorldDeployment } = require("./broadcast");
const { WatchTaskProvider, TASK_TYPE } = require("./watch");

let client;
let outputChannel;
let conditionFeatures;
let toolchainManager;
let restartChain = Promise.resolve();
let worlds;

async function activate(context) {
  outputChannel = vscode.window.createOutputChannel("Storyteller", { log: true });
  toolchainManager = new ToolchainManager({
    storageDir: context.globalStorageUri.fsPath,
    log: (message) => outputChannel.appendLine(message),
  });
  conditionFeatures = new ConditionFeatures(
    () => (client && client.state === State.Running ? client : undefined),
    outputChannel,
  );
  worlds = new Map();
  const worldBroadcast = createWorldBroadcastListener(
    (world) => {
      worlds.set(world.worldPath, { ...world, receivedAt: Date.now() });
    },
    (error) => {
      outputChannel.appendLine(`world broadcast listener failed: ${error.message ?? error}`);
    },
  );
  context.subscriptions.push(
    outputChannel,
    conditionFeatures,
    { dispose: () => worldBroadcast.close() },
    vscode.commands.registerCommand("storyteller.selectWorld", selectWorld),
    vscode.commands.registerCommand("storyteller.downloadStc", downloadToolchain),
    vscode.languages.registerDocumentFormattingEditProvider(
      { language: "storyteller-dialog" },
      new StorytellerFormatProvider(outputChannel, resolveExecutable),
    ),
    vscode.tasks.registerTaskProvider(
      TASK_TYPE,
      new WatchTaskProvider({
        resolveStc: resolveExecutable,
        outputChannel,
        selectWorld,
      }),
    ),
  );

  context.subscriptions.push(
    vscode.workspace.onDidChangeConfiguration((event) => {
      if (event.affectsConfiguration("storyteller.stcPath")) {
        restartChain = restartChain
          .then(() => restartClient())
          .catch((error) => {
            reportError(`language server restart failed: ${error.message ?? error}`);
          });
      }
      if (event.affectsConfiguration("storyteller.editor.lintCondition")) {
        conditionFeatures.refreshConfiguration();
      }
    }),
  );

  await startClient();
}

function downloadStcWithProgress() {
  return vscode.window.withProgress(
    {
      location: vscode.ProgressLocation.Notification,
      title: "Storyteller: Downloading stc toolchain",
      cancellable: true,
    },
    async (progress, token) => {
      const controller = new AbortController();
      const cancellation = token.onCancellationRequested(() => controller.abort());
      try {
        return await toolchainManager.downloadLatest({
          signal: controller.signal,
          onProgress: (message, increment) => {
            progress.report({ message, increment });
          },
        });
      } finally {
        cancellation.dispose();
      }
    },
  );
}

function resolveExecutable() {
  return resolveStc({
    toolchainManager,
    downloadStc: downloadStcWithProgress,
  });
}

async function downloadToolchain() {
  let result;
  try {
    result = await downloadStcWithProgress();
  } catch (error) {
    if (error && error.name === "AbortError") {
      outputChannel.appendLine("stc toolchain download cancelled");
      return;
    }
    const message = `failed to download stc toolchain: ${error.message ?? error}`;
    outputChannel.appendLine(message);
    vscode.window.showErrorMessage(`Storyteller: ${message}`);
    return;
  }
  if (result.alreadyInstalled) {
    vscode.window.showInformationMessage(`Storyteller: stc ${result.tag} is already up to date.`);
  } else {
    vscode.window.showInformationMessage(`Storyteller: installed stc ${result.tag}.`);
  }
  const configured = vscode.workspace.getConfiguration("storyteller").get("stcPath", "").trim();
  if (configured === "") {
    restartChain = restartChain
      .then(() => restartClient())
      .catch((error) => {
        reportError(`language server restart failed: ${error.message ?? error}`);
      });
    await restartChain;
  }
}

async function selectWorld(targetFolder) {
  const folder = targetFolder ?? vscode.workspace.workspaceFolders?.[0]?.uri.fsPath;
  if (!folder) {
    vscode.window.showErrorMessage("Storyteller: open a workspace folder to configure its world.");
    return;
  }
  const now = Date.now();
  const available = [...worlds.values()]
    .filter((world) => now - world.receivedAt <= 10000)
    .sort((left, right) => right.receivedAt - left.receivedAt);
  if (available.length === 0) {
    vscode.window.showErrorMessage(
      "Storyteller: no world broadcast received. Enable debug mode with /st debug while a local world is open.",
    );
    return;
  }
  const items = available.map((world) => ({
    label: world.worldName,
    description: `Minecraft ${world.gameVersion}`,
    detail: world.worldPath,
    world,
  }));
  const selected = await vscode.window.showQuickPick(items, {
    placeHolder: "Select the Minecraft world used by stc build --watch",
    matchOnDescription: true,
    matchOnDetail: true,
  });
  if (!selected) {
    return;
  }
  let file;
  try {
    file = writeWorldDeployment(folder, selected.world.worldPath);
  } catch (error) {
    vscode.window.showErrorMessage(`Storyteller: ${error.message ?? error}`);
    return;
  }
  vscode.window.showInformationMessage(`Storyteller: build.watch.outputWorldDir updated in ${file}`);
}

async function startClient() {
  let executable;
  try {
    executable = await resolveExecutable();
  } catch (error) {
    if (error && error.name === "AbortError") {
      outputChannel.appendLine("stc toolchain download cancelled");
      return;
    }
    reportError(error.message ?? String(error));
    return;
  }
  outputChannel.appendLine(`stc executable: ${executable}`);
  const folder = vscode.workspace.workspaceFolders?.[0]?.uri.fsPath;
  const serverOptions = {
    command: executable,
    args: ["lsp"],
    transport: TransportKind.stdio,
  };
  if (folder) {
    serverOptions.options = { cwd: folder };
  }
  const clientOptions = {
    documentSelector: [{ scheme: "file", language: "storyteller-dialog" }],
    outputChannel,
  };
  const next = new LanguageClient("storyteller-dialog", "Storyteller Dialog", serverOptions, clientOptions);
  client = next;
  next.onDidChangeState((event) => {
    if (event.newState === State.Running) {
      conditionFeatures.refreshSymbols();
    }
  });
  try {
    await next.start();
  } catch (error) {
    outputChannel.appendLine(`language server failed to start: ${error.message ?? error}`);
    if (client === next) {
      client = undefined;
    }
    reportError(`language server failed to start: ${error.message ?? error}`);
  }
}

async function restartClient() {
  const previous = client;
  client = undefined;
  if (previous) {
    try {
      await previous.stop();
    } catch (error) {
      outputChannel.appendLine(`failed to stop the language server: ${error.message ?? error}`);
    }
  }
  await startClient();
}

function reportError(message) {
  outputChannel.appendLine(message);
  const downloadAction = "Download stc";
  const settingsAction = "Open Settings";
  vscode.window
    .showErrorMessage(`Storyteller: ${message}`, downloadAction, settingsAction)
    .then((selection) => {
      if (selection === downloadAction) {
        vscode.commands.executeCommand("storyteller.downloadStc");
      } else if (selection === settingsAction) {
        vscode.commands.executeCommand("workbench.action.openSettings", "storyteller.stcPath");
      }
    });
}

class StorytellerFormatProvider {
  constructor(output, resolve) {
    this.output = output;
    this.resolve = resolve;
  }

  async provideDocumentFormattingEdits(document, _options, token) {
    const text = document.getText();
    let executable;
    try {
      executable = await this.resolve();
    } catch (error) {
      this.report(error.message ?? String(error));
      return undefined;
    }
    let formatted;
    try {
      formatted = await runFormatter(executable, text, token);
    } catch (error) {
      if (token && token.isCancellationRequested) {
        return undefined;
      }
      this.report(`format failed: ${error.message ?? error}`);
      return undefined;
    }
    if (formatted === text) {
      return [];
    }
    const range = new vscode.Range(document.positionAt(0), document.positionAt(text.length));
    return [vscode.TextEdit.replace(range, formatted)];
  }

  report(message) {
    this.output.appendLine(message);
    vscode.window.showErrorMessage(`Storyteller: ${message}`);
  }
}

function runFormatter(executable, text, token) {
  return new Promise((resolve, reject) => {
    const child = spawn(executable, ["fmt", "-"], { stdio: ["pipe", "pipe", "pipe"] });
    let stdout = "";
    let stderr = "";
    child.stdout.setEncoding("utf8");
    child.stderr.setEncoding("utf8");
    child.stdout.on("data", (chunk) => {
      stdout += chunk;
    });
    child.stderr.on("data", (chunk) => {
      stderr += chunk;
    });
    const cancellation = token
      ? token.onCancellationRequested(() => {
          child.kill();
        })
      : undefined;
    child.on("error", (error) => {
      cancellation?.dispose();
      reject(error);
    });
    let stdinFailed = false;
    child.stdin.on("error", () => {
      stdinFailed = true;
    });
    child.on("close", (code) => {
      cancellation?.dispose();
      if (token?.isCancellationRequested) {
        reject(new Error("formatting cancelled"));
        return;
      }
      if (stdinFailed) {
        reject(new Error(stderr.trim() || "failed to send the document to stc"));
        return;
      }
      if (code !== 0) {
        reject(new Error(stderr.trim() || `stc exited with code ${code}`));
        return;
      }
      if (stdout === "" && text.trim() !== "") {
        reject(new Error("stc returned empty output"));
        return;
      }
      resolve(stdout);
    });
    child.stdin.end(text);
  });
}

function deactivate() {
  const current = client;
  client = undefined;
  return current ? current.stop() : undefined;
}

module.exports = { activate, deactivate };
