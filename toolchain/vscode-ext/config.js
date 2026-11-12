const fs = require("fs");
const path = require("path");

const CONFIG_FILE = "stc.json";
const OVERRIDES_FILE = path.join(".stc", "overrides.json");
const LINT_JAVASCRIPT_KEY = "editor.lintJavaScript";
const OUTPUT_WORLD_KEY = "build.watch.outputWorldDir";

function findConfigRoot(startDir) {
  let directory = path.resolve(startDir);
  for (;;) {
    const candidate = path.join(directory, CONFIG_FILE);
    let info;
    try {
      info = fs.statSync(candidate);
    } catch (error) {
      if (error.code !== "ENOENT") {
        throw new Error(`cannot read ${candidate}: ${error.message}`);
      }
    }
    if (info) {
      if (!info.isFile()) {
        throw new Error(`${candidate} is not a regular file`);
      }
      return directory;
    }
    const parent = path.dirname(directory);
    if (parent === directory) {
      return undefined;
    }
    directory = parent;
  }
}

function loadConfig(root) {
  let lintJavaScript;
  let outputWorldDir;
  for (const name of [CONFIG_FILE, OVERRIDES_FILE]) {
    const file = path.join(root, name);
    let content;
    try {
      content = fs.readFileSync(file, "utf8");
    } catch (error) {
      if (error.code === "ENOENT") {
        continue;
      }
      throw new Error(`cannot read ${file}: ${error.message}`);
    }
    let parsed;
    try {
      parsed = JSON.parse(content);
    } catch (error) {
      throw new Error(`cannot parse ${file}: ${error.message}`);
    }
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      throw new Error(`${file} must contain a JSON object`);
    }
    if (Object.prototype.hasOwnProperty.call(parsed, LINT_JAVASCRIPT_KEY)) {
      const value = parsed[LINT_JAVASCRIPT_KEY];
      if (typeof value !== "boolean") {
        throw new Error(`${LINT_JAVASCRIPT_KEY} must be a boolean in ${file}`);
      }
      lintJavaScript = value;
    }
    if (Object.prototype.hasOwnProperty.call(parsed, OUTPUT_WORLD_KEY)) {
      const value = parsed[OUTPUT_WORLD_KEY];
      if (typeof value !== "string" || value.trim() === "") {
        throw new Error(`${OUTPUT_WORLD_KEY} must be a non-empty string in ${file}`);
      }
      outputWorldDir = value;
    }
  }
  return { lintJavaScript, outputWorldDir };
}

function lintJavaScriptForFile(filePath) {
  const root = findConfigRoot(path.dirname(filePath));
  if (!root) {
    return undefined;
  }
  return loadConfig(root).lintJavaScript;
}

function resolveLintJavaScript(workspaceFolderValue, workspaceValue, projectValue, globalValue) {
  for (const value of [workspaceFolderValue, workspaceValue, projectValue, globalValue]) {
    if (typeof value === "boolean") {
      return value;
    }
  }
  return true;
}

module.exports = { findConfigRoot, loadConfig, lintJavaScriptForFile, resolveLintJavaScript };
