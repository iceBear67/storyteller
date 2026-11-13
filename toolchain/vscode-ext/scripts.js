const vscode = require("vscode");
const { memberAccessAt, isPropertyName, stateMembers } = require("./scriptSymbols");
const { scriptCompletionForFile, resolveScriptCompletion } = require("./config");

const LANGUAGE_ID = "javascript";
const SELECTORS = [
  { language: LANGUAGE_ID, scheme: "file", pattern: "**/data/*/scripts/*.js" },
  { language: LANGUAGE_ID, scheme: "file", pattern: "**/data/*/scripts/**/*.js" },
];
const TRIGGER_CHARACTERS = [".", '"', "'"];
const DIALOG_PATTERNS = ["**/data/*/dialog/*.txt", "**/data/*/dialog/**/*.txt"];

class ScriptFeatures {
  constructor(getClient, outputChannel) {
    this.getClient = getClient;
    this.output = outputChannel;
    this.responses = new Map();
    this.failureReported = false;
    this.configurationFailureReported = false;
    this.disposed = false;
    this.disposables = [
      vscode.languages.registerCompletionItemProvider(
        SELECTORS,
        {
          provideCompletionItems: (document, position) =>
            this.provideCompletionItems(document, position),
        },
        ...TRIGGER_CHARACTERS,
      ),
      vscode.workspace.onDidChangeTextDocument((event) => {
        if (event.document.languageId === "storyteller-dialog") {
          this.responses.clear();
        }
      }),
    ];
    for (const pattern of DIALOG_PATTERNS) {
      const watcher = vscode.workspace.createFileSystemWatcher(pattern);
      const invalidate = () => this.responses.clear();
      this.disposables.push(
        watcher,
        watcher.onDidChange(invalidate),
        watcher.onDidCreate(invalidate),
        watcher.onDidDelete(invalidate),
      );
    }
  }

  dispose() {
    this.disposed = true;
    for (const disposable of this.disposables) {
      disposable.dispose();
    }
    this.disposables.length = 0;
    this.responses.clear();
  }

  async provideCompletionItems(document, position) {
    if (this.disposed || !this.scriptCompletionFor(document)) {
      return undefined;
    }
    const access = memberAccessAt(document.lineAt(position.line).text.slice(0, position.character));
    if (!access) {
      return undefined;
    }
    try {
      const response = await this.responseFor(document);
      if (this.disposed) {
        return undefined;
      }
      this.failureReported = false;
      return stateMembers(response, access.scope)
        .filter((member) => access.quote || isPropertyName(member.name))
        .filter((member) => !access.quote || !member.name.includes(access.quote))
        .map((member) => completionItem(member, access, position));
    } catch (error) {
      this.reportFailure(error);
      return undefined;
    }
  }

  scriptCompletionFor(document) {
    if (document.uri.scheme !== "file") {
      return true;
    }
    const inspected = vscode.workspace
      .getConfiguration("storyteller", document.uri)
      .inspect("editor.scriptCompletion");
    let project;
    try {
      project = scriptCompletionForFile(document.uri.fsPath);
    } catch (error) {
      this.reportConfigurationFailure(error);
    }
    return resolveScriptCompletion(
      inspected?.workspaceFolderValue,
      inspected?.workspaceValue,
      project,
      inspected?.globalValue,
    );
  }

  async responseFor(document) {
    const client = this.getClient();
    if (!client) {
      throw new Error("the language server is not running");
    }
    const key = document.uri.toString();
    const cached = this.responses.get(key);
    if (cached && cached.client === client) {
      return cached.response;
    }
    const response = await client.sendRequest("workspace/executeCommand", {
      command: "storyteller.stateSymbols",
      arguments: [key],
    });
    this.responses.set(key, { client, response });
    return response;
  }

  reportFailure(error) {
    const message = error instanceof Error ? error.message : String(error);
    this.output.appendLine(`script state completion failed: ${message}`);
    if (this.failureReported) {
      return;
    }
    this.failureReported = true;
    vscode.window.showErrorMessage(
      `Storyteller: script state completion failed (${message}). Rebuild or update stc, then reload the window.`,
    );
  }

  reportConfigurationFailure(error) {
    const message = error instanceof Error ? error.message : String(error);
    this.output.appendLine(`workspace configuration failed: ${message}`);
    if (this.configurationFailureReported) {
      return;
    }
    this.configurationFailureReported = true;
    vscode.window.showErrorMessage(`Storyteller: workspace configuration failed (${message})`);
  }
}

function completionItem(member, access, position) {
  const item = new vscode.CompletionItem(member.name, vscode.CompletionItemKind.Property);
  item.detail = member.type;
  item.filterText = member.name;
  if (access.quote) {
    item.range = new vscode.Range(position.translate(0, -access.prefix.length), position);
  }
  return item;
}

module.exports = { ScriptFeatures };
