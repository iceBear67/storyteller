const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("fs");
const os = require("os");
const path = require("path");
const { parseAnnouncement, writeWorldDeployment } = require("./broadcast");

function tempDir(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "stc-broadcast-"));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  return dir;
}

function announcement(overrides) {
  return Buffer.from(
    JSON.stringify({
      type: "storyteller.world",
      worldName: "New World",
      worldPath: "/home/user/run/saves/New World",
      gameVersion: "26.3",
      ...overrides,
    }),
  );
}

test("parses a world announcement", () => {
  assert.deepEqual(parseAnnouncement(announcement()), {
    worldName: "New World",
    worldPath: "/home/user/run/saves/New World",
    gameVersion: "26.3",
  });
});

test("ignores unrelated and malformed messages", () => {
  const messages = [
    Buffer.from("not json"),
    Buffer.from("null"),
    Buffer.from(JSON.stringify({ type: "other" })),
    announcement({ worldName: 1 }),
    announcement({ worldPath: "" }),
    announcement({ gameVersion: undefined }),
  ];
  for (const message of messages) {
    assert.equal(parseAnnouncement(message), undefined);
  }
});

test("writes a relative world directory", (t) => {
  const root = tempDir(t);
  const world = path.join(root, "saves", "New World");
  const file = writeWorldDeployment(root, world);
  assert.equal(file, path.join(root, ".stc", "overrides.json"));
  assert.deepEqual(JSON.parse(fs.readFileSync(file, "utf8")), {
    "build.watch.outputWorldDir": path.join("saves", "New World"),
  });
});

test("keeps other override keys", (t) => {
  const root = tempDir(t);
  const file = path.join(root, ".stc", "overrides.json");
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, `{"editor.lintJavaScript":false}`);
  writeWorldDeployment(root, path.join(root, "..", "run", "saves", "New World"));
  assert.deepEqual(JSON.parse(fs.readFileSync(file, "utf8")), {
    "editor.lintJavaScript": false,
    "build.watch.outputWorldDir": path.join("..", "run", "saves", "New World"),
  });
});

test("rejects a malformed overrides file", (t) => {
  const root = tempDir(t);
  const file = path.join(root, ".stc", "overrides.json");
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, `{`);
  assert.throws(() => writeWorldDeployment(root, path.join(root, "world")), /cannot parse/);

  fs.writeFileSync(file, "[]");
  assert.throws(() => writeWorldDeployment(root, path.join(root, "world")), /must contain a JSON object/);
});
