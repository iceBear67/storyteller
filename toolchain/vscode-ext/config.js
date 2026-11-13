const fs = require("fs");
const path = require("path");

const CONFIG_FILE = "stc.json";
const OVERRIDES_FILE = path.join(".stc", "overrides.json");
const LINT_CONDITION_KEY = "editor.lintCondition";
const SCRIPT_COMPLETION_KEY = "editor.scriptCompletion";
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
  let lintCondition;
  let scriptCompletion;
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
    if (Object.prototype.hasOwnProperty.call(parsed, LINT_CONDITION_KEY)) {
      const value = parsed[LINT_CONDITION_KEY];
      if (typeof value !== "boolean") {
        throw new Error(`${LINT_CONDITION_KEY} must be a boolean in ${file}`);
      }
      lintCondition = value;
    }
    if (Object.prototype.hasOwnProperty.call(parsed, SCRIPT_COMPLETION_KEY)) {
      const value = parsed[SCRIPT_COMPLETION_KEY];
      if (typeof value !== "boolean") {
        throw new Error(`${SCRIPT_COMPLETION_KEY} must be a boolean in ${file}`);
      }
      scriptCompletion = value;
    }
    if (Object.prototype.hasOwnProperty.call(parsed, OUTPUT_WORLD_KEY)) {
      const value = parsed[OUTPUT_WORLD_KEY];
      if (typeof value !== "string" || value.trim() === "") {
        throw new Error(`${OUTPUT_WORLD_KEY} must be a non-empty string in ${file}`);
      }
      outputWorldDir = value;
    }
  }
  return { lintCondition, scriptCompletion, outputWorldDir };
}

function lintConditionForFile(filePath) {
  const root = findConfigRoot(path.dirname(filePath));
  if (!root) {
    return undefined;
  }
  return loadConfig(root).lintCondition;
}

function scriptCompletionForFile(filePath) {
  const root = findConfigRoot(path.dirname(filePath));
  if (!root) {
    return undefined;
  }
  return loadConfig(root).scriptCompletion;
}

function resolveLintCondition(workspaceFolderValue, workspaceValue, projectValue, globalValue) {
  for (const value of [workspaceFolderValue, workspaceValue, projectValue, globalValue]) {
    if (typeof value === "boolean") {
      return value;
    }
  }
  return true;
}

function resolveScriptCompletion(workspaceFolderValue, workspaceValue, projectValue, globalValue) {
  for (const value of [workspaceFolderValue, workspaceValue, projectValue, globalValue]) {
    if (typeof value === "boolean") {
      return value;
    }
  }
  return true;
}

module.exports = {
  findConfigRoot,
  loadConfig,
  lintConditionForFile,
  scriptCompletionForFile,
  resolveLintCondition,
  resolveScriptCompletion,
};
