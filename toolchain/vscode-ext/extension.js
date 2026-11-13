const { spawn } = require("child_process");
const vscode = require("vscode");
const { LanguageClient, State, TransportKind } = require("vscode-languageclient/node");
const { resolveStc } = require("./stcPath");
const { ConditionFeatures } = require("./conditions");
const { ScriptFeatures } = require("./scripts");
const { createWorldBroadcastListener, writeWorldDeployment } = require("./broadcast");
const { WatchTaskProvider, TASK_TYPE } = require("./watch");

let client;
let outputChannel;
let conditionFeatures;
let scriptFeatures;
let restartChain = Promise.resolve();
let worlds;

async function activate(context) {
  outputChannel = vscode.window.createOutputChannel("Storyteller", { log: true });
  conditionFeatures = new ConditionFeatures(
    () => (client && client.state === State.Running ? client : undefined),
    outputChannel,
  );
  scriptFeatures = new ScriptFeatures(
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
    scriptFeatures,
    { dispose: () => worldBroadcast.close() },
    vscode.commands.registerCommand("storyteller.selectWorld", selectWorld),
    vscode.languages.registerDocumentFormattingEditProvider(
      { language: "storyteller-dialog" },
      new StorytellerFormatProvider(outputChannel),
    ),
    vscode.tasks.registerTaskProvider(
      TASK_TYPE,
      new WatchTaskProvider({
        resolveStc,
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
    executable = resolveStc();
  } catch (error) {
    reportError(error.message);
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
  const action = "Open Settings";
  vscode.window.showErrorMessage(`Storyteller: ${message}`, action).then((selection) => {
    if (selection === action) {
      vscode.commands.executeCommand("workbench.action.openSettings", "storyteller.stcPath");
    }
  });
}

class StorytellerFormatProvider {
  constructor(output) {
    this.output = output;
  }

  async provideDocumentFormattingEdits(document, _options, token) {
    const text = document.getText();
    let executable;
    try {
      executable = resolveStc();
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
