const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("fs");
const os = require("os");
const path = require("path");
const { findConfigRoot, loadConfig, lintJavaScriptForFile } = require("./config");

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

test("defaults to enabled without a config", (t) => {
  const root = tempDir(t);
  assert.equal(lintJavaScriptForFile(dialogFile(root)), true);
});

test("reads editor.lintJavaScript from stc.json", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{"editor.lintJavaScript":false}`);
  assert.equal(lintJavaScriptForFile(dialogFile(root)), false);
});

test("overrides win over stc.json", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{"editor.lintJavaScript":true}`);
  writeFile(root, path.join(".stc", "overrides.json"), `{"editor.lintJavaScript":false}`);
  assert.equal(lintJavaScriptForFile(dialogFile(root)), false);

  writeFile(root, "stc.json", `{"editor.lintJavaScript":false}`);
  writeFile(root, path.join(".stc", "overrides.json"), `{"editor.lintJavaScript":true}`);
  assert.equal(lintJavaScriptForFile(dialogFile(root)), true);
});

test("ignores unknown keys", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{"editor.lintJavaScript":false,"unknown.key":5}`);
  assert.equal(lintJavaScriptForFile(dialogFile(root)), false);
});

test("requires a boolean value", (t) => {
  const shared = tempDir(t);
  writeFile(shared, "stc.json", `{"editor.lintJavaScript":"false"}`);
  assert.throws(() => lintJavaScriptForFile(dialogFile(shared)), /must be a boolean/);

  const override = tempDir(t);
  writeFile(override, "stc.json", "{}");
  writeFile(override, path.join(".stc", "overrides.json"), `{"editor.lintJavaScript":null}`);
  assert.throws(() => loadConfig(override), /must be a boolean/);
});

test("rejects malformed json", (t) => {
  const root = tempDir(t);
  writeFile(root, "stc.json", `{`);
  assert.throws(() => lintJavaScriptForFile(dialogFile(root)), /cannot parse/);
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
  writeFile(root, path.join(".stc", "overrides.json"), `{"editor.lintJavaScript":false}`);
  assert.equal(lintJavaScriptForFile(dialogFile(root)), true);
});
