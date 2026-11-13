const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("fs");
const os = require("os");
const path = require("path");
const {
  findConfigRoot,
  loadConfig,
  lintConditionForFile,
  scriptCompletionForFile,
  resolveLintCondition,
  resolveScriptCompletion,
} = require("./config");

function tempDir(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "stc-config-"));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  return dir;
}

function writeFile(root, name, content) {
  const file = path.join(root, name);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, content);
  return file;
}

function dialogFile(root) {
  return writeFile(root, path.join("data", "demo", "dialog", "start.txt"), "Alice: hi\n");
}

function scriptFile(root) {
  return writeFile(root, path.join("data", "demo", "scripts", "quest.js"), "return;\n");
}

test("leaves editor.lintCondition undefined without a config", (t) => {
  const root = tempDir(t);
  assert.equal(lintConditionForFile(dialogFile(root)), undefined);
});

test("resolves lint condition precedence", () => {
  assert.equal(resolveLintCondition(true, false, false, false), true);
  assert.equal(resolveLintCondition(undefined, true, false, false), true);
  assert.equal(resolveLintCondition(undefined, undefined, false, true), false);
  assert.equal(resolveLintCondition(undefined, undefined, undefined, false), false);
  assert.equal(resolveLintCondition(undefined, undefined, undefined, undefined), true);
  assert.equal(resolveLintCondition("true", undefined, false, undefined), false);
});

test("reads editor.lintCondition from stc.json", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{"editor.lintCondition":false}`);
  assert.equal(lintConditionForFile(dialogFile(root)), false);
});

test("overrides win over stc.json", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{"editor.lintCondition":true}`);
  writeFile(root, path.join(".stc", "overrides.json"), `{"editor.lintCondition":false}`);
  assert.equal(lintConditionForFile(dialogFile(root)), false);

  writeFile(root, "stc.json", `{"editor.lintCondition":false}`);
  writeFile(root, path.join(".stc", "overrides.json"), `{"editor.lintCondition":true}`);
  assert.equal(lintConditionForFile(dialogFile(root)), true);
});

test("leaves editor.scriptCompletion undefined without a config", (t) => {
  const root = tempDir(t);
  assert.equal(scriptCompletionForFile(scriptFile(root)), undefined);
});

test("resolves script completion precedence", () => {
  assert.equal(resolveScriptCompletion(true, false, false, false), true);
  assert.equal(resolveScriptCompletion(undefined, true, false, false), true);
  assert.equal(resolveScriptCompletion(undefined, undefined, false, true), false);
  assert.equal(resolveScriptCompletion(undefined, undefined, undefined, false), false);
  assert.equal(resolveScriptCompletion(undefined, undefined, undefined, undefined), true);
  assert.equal(resolveScriptCompletion("true", undefined, false, undefined), false);
});

test("reads editor.scriptCompletion from stc.json", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{"editor.scriptCompletion":false}`);
  assert.equal(scriptCompletionForFile(scriptFile(root)), false);
});

test("overrides win for editor.scriptCompletion", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{"editor.scriptCompletion":true}`);
  writeFile(root, path.join(".stc", "overrides.json"), `{"editor.scriptCompletion":false}`);
  assert.equal(scriptCompletionForFile(scriptFile(root)), false);

  writeFile(root, "stc.json", `{"editor.scriptCompletion":false}`);
  writeFile(root, path.join(".stc", "overrides.json"), `{"editor.scriptCompletion":true}`);
  assert.equal(scriptCompletionForFile(scriptFile(root)), true);
});

test("requires a boolean value for editor.scriptCompletion", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{"editor.scriptCompletion":"false"}`);
  assert.throws(() => scriptCompletionForFile(scriptFile(root)), /must be a boolean/);
});

test("reads build.watch.outputWorldDir from stc.json", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{"build.watch.outputWorldDir":"../saves/demo"}`);
  assert.equal(loadConfig(root).outputWorldDir, "../saves/demo");
});

test("overrides win for build.watch.outputWorldDir", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{"build.watch.outputWorldDir":"../saves/first"}`);
  writeFile(root, path.join(".stc", "overrides.json"), `{"build.watch.outputWorldDir":"../saves/second"}`);
  assert.equal(loadConfig(root).outputWorldDir, "../saves/second");
});

test("leaves build.watch.outputWorldDir undefined without a config value", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", "{}");
  assert.equal(loadConfig(root).outputWorldDir, undefined);
});

test("requires a non-empty string for build.watch.outputWorldDir", (t) => {
  for (const value of [`"  "`, "5", "null"]) {
    const root = tempDir(t);
    writeFile(root, "stc.json", `{"build.watch.outputWorldDir":${value}}`);
    assert.throws(() => loadConfig(root), /must be a non-empty string/);
  }
});

test("ignores unknown keys", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{"editor.lintCondition":false,"unknown.key":5}`);
  assert.equal(lintConditionForFile(dialogFile(root)), false);
});

test("requires a boolean value", (t) => {
  const shared = tempDir(t);
  writeFile(shared, "stc.json", `{"editor.lintCondition":"false"}`);
  assert.throws(() => lintConditionForFile(dialogFile(shared)), /must be a boolean/);

  const override = tempDir(t);
  writeFile(override, "stc.json", "{}");
  writeFile(override, path.join(".stc", "overrides.json"), `{"editor.lintCondition":null}`);
  assert.throws(() => loadConfig(override), /must be a boolean/);
});

test("rejects malformed json", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{`);
  assert.throws(() => lintConditionForFile(dialogFile(root)), /cannot parse/);
});

test("rejects a non-object top level", (t) => {
  for (const content of ["[]", "null", `"value"`]) {
    const root = tempDir(t);
    writeFile(root, "stc.json", content);
    assert.throws(() => loadConfig(root), /must contain a JSON object/);
  }
});

test("finds the nearest config root", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", "{}");
  const nested = path.join(root, "one", "two");
  fs.mkdirSync(nested, { recursive: true });
  assert.equal(findConfigRoot(nested), root);
  assert.equal(findConfigRoot(tempDir(t)), undefined);
});

test("rejects a config directory", (t) => {
  const root = tempDir(t);
  fs.mkdirSync(path.join(root, "stc.json"));
  assert.throws(() => findConfigRoot(root), /is not a regular file/);
});

test("ignores overrides without stc.json", (t) => {
  const root = tempDir(t);
  writeFile(root, path.join(".stc", "overrides.json"), `{"editor.lintCondition":false}`);
  assert.equal(lintConditionForFile(dialogFile(root)), undefined);
});
