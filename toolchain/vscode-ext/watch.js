const { spawn } = require("child_process");
const vscode = require("vscode");
const { loadConfig } = require("./config");

const TASK_TYPE = "storyteller.watch";
const TASK_NAME = "stc: build --watch";
const TASK_SOURCE = "storyteller";

class WatchTaskProvider {
  constructor(dependencies) {
    this.dependencies = dependencies;
  }

  provideTasks() {
    const folders = vscode.workspace.workspaceFolders ?? [];
    return folders.map((folder) => createTask(folder.uri.fsPath, folder, this.dependencies));
  }

  resolveTask(task) {
    const folderPath = task.definition.workspaceFolder;
    if (task.definition.type !== TASK_TYPE || typeof folderPath !== "string" || folderPath === "") {
      return undefined;
    }
    return createTask(folderPath, task.scope ?? vscode.TaskScope.Workspace, this.dependencies);
  }
}

function currentLogTheme() {
  const kind = vscode.window.activeColorTheme.kind;
  return kind === vscode.ColorThemeKind.Light || kind === vscode.ColorThemeKind.HighContrastLight
    ? "light"
    : "dark";
}

function createTask(folderPath, scope, dependencies) {
  const execution = new vscode.CustomExecution(() =>
    Promise.resolve(new WatchTerminal(folderPath, dependencies)),
  );
  return new vscode.Task(
    { type: TASK_TYPE, workspaceFolder: folderPath },
    scope,
    TASK_NAME,
    TASK_SOURCE,
    execution,
  );
}

class WatchTerminal {
  constructor(folderPath, dependencies) {
    this.folderPath = folderPath;
    this.dependencies = dependencies;
    this.child = undefined;
    this.closed = false;
    this.writeEmitter = new vscode.EventEmitter();
    this.closeEmitter = new vscode.EventEmitter();
  }

  get onDidWrite() {
    return this.writeEmitter.event;
  }

  get onDidClose() {
    return this.closeEmitter.event;
  }

  async open() {
    let executable;
    try {
      executable = await this.dependencies.resolveStc();
    } catch (error) {
      this.fail(`cannot resolve the stc executable: ${error.message ?? error}`);
      return;
    }
    if (this.closed) {
      return;
    }
    let config;
    try {
      config = loadConfig(this.folderPath);
    } catch (error) {
      this.fail(`cannot read the stc configuration: ${error.message ?? error}`);
      return;
    }
    if (config.outputWorldDir === undefined) {
      this.warnMissingWorld();
    }
    this.start(executable);
  }

  start(executable) {
    this.line(`running ${executable} build --watch in ${this.folderPath}`);
    const child = spawn(
      executable,
      ["build", "--watch", "--log-theme", currentLogTheme(), "--color", "always"],
      { cwd: this.folderPath },
    );
    this.child = child;
    child.stdout.setEncoding("utf8");
    child.stderr.setEncoding("utf8");
    child.stdout.on("data", (chunk) => this.write(chunk));
    child.stderr.on("data", (chunk) => this.write(chunk));
    child.on("error", (error) => {
      this.dependencies.outputChannel.appendLine(`stc build --watch failed: ${error.message ?? error}`);
      this.fail(`failed to start stc: ${error.message ?? error}`);
    });
    child.on("close", (code, signal) => {
      if (signal) {
        this.line(`stc build --watch stopped by ${signal}`);
      } else {
        this.line(`stc build --watch exited with code ${code}`);
      }
      this.finish(code ?? 1);
    });
  }

  warnMissingWorld() {
    const action = "Select World";
    vscode.window
      .showWarningMessage(
        "Storyteller: build.watch.outputWorldDir is not configured in stc.json or .stc/overrides.json. stc build --watch writes build/assets.zip and build/data.zip until a world is selected.",
        action,
      )
      .then((selection) => {
        if (selection !== action) {
          return undefined;
        }
        return Promise.resolve(this.dependencies.selectWorld(this.folderPath)).catch((error) => {
          this.dependencies.outputChannel.appendLine(`world selection failed: ${error.message ?? error}`);
        });
      });
  }

  write(text) {
    if (!this.closed) {
      this.writeEmitter.fire(text.replace(/\r?\n/g, "\r\n"));
    }
  }

  line(text) {
    this.write(`${text}\n`);
  }

  fail(message) {
    this.line(message);
    this.finish(1);
  }

  finish(code) {
    if (this.closed) {
      return;
    }
    this.closed = true;
    this.closeEmitter.fire(code);
  }

  close() {
    this.closed = true;
    if (this.child) {
      this.child.kill();
    }
  }
}

module.exports = { WatchTaskProvider, TASK_TYPE };
