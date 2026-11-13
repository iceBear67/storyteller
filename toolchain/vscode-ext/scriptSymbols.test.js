const test = require("node:test");
const assert = require("node:assert/strict");
const { memberAccessAt, isPropertyName, stateMembers } = require("./scriptSymbols");

test("matches dot access on state", () => {
  assert.deepEqual(memberAccessAt("state."), { scope: "state", prefix: "", quote: undefined });
  assert.deepEqual(memberAccessAt("globalState.co"), {
    scope: "globalState",
    prefix: "co",
    quote: undefined,
  });
  assert.deepEqual(memberAccessAt("if (state.visits > 0) { return state.fl"), {
    scope: "state",
    prefix: "fl",
    quote: undefined,
  });
  assert.deepEqual(memberAccessAt("state?.flag"), {
    scope: "state",
    prefix: "flag",
    quote: undefined,
  });
});

test("ignores property access on other values", () => {
  assert.equal(memberAccessAt("foo.state."), undefined);
  assert.equal(memberAccessAt("my_state."), undefined);
  assert.equal(memberAccessAt("globalThis.state."), undefined);
  assert.equal(memberAccessAt("stateful."), undefined);
  assert.equal(memberAccessAt("state"), undefined);
});

test("matches bracket access on state", () => {
  assert.deepEqual(memberAccessAt('state["'), { scope: "state", prefix: "", quote: '"' });
  assert.deepEqual(memberAccessAt('state["fo'), { scope: "state", prefix: "fo", quote: '"' });
  assert.deepEqual(memberAccessAt("globalState['a.b"), {
    scope: "globalState",
    prefix: "a.b",
    quote: "'",
  });
  assert.equal(memberAccessAt('foo["bar"]'), undefined);
  assert.equal(memberAccessAt('state ["foo'), undefined);
});

test("scopes state members", () => {
  const response = {
    player: [
      { name: "score", type: "number" },
      { name: "name", type: "string" },
      { name: "score", type: "number" },
    ],
    global: [{ name: "stage", type: "number" }],
  };
  assert.deepEqual(stateMembers(response, "state"), [
    { name: "score", type: "number" },
    { name: "name", type: "string" },
  ]);
  assert.deepEqual(stateMembers(response, "globalState"), [{ name: "stage", type: "number" }]);
});

test("rejects malformed symbol responses", () => {
  assert.throws(() => stateMembers(undefined, "state"), /invalid state symbol response/);
  assert.throws(() => stateMembers({ global: [] }, "state"), /invalid state symbol response/);
  assert.throws(
    () => stateMembers({ player: [{ name: "score", type: "boolean" }], global: [] }, "elsewhere"),
    /unknown state scope/,
  );
  assert.throws(
    () => stateMembers({ player: [{ name: 5, type: "number" }], global: [] }, "state"),
    /invalid state symbol/,
  );
  assert.throws(
    () => stateMembers({ player: [{ name: "score", type: "integer" }], global: [] }, "state"),
    /invalid state symbol/,
  );
});

test("recognizes property names", () => {
  assert.equal(isPropertyName("score"), true);
  assert.equal(isPropertyName("_score$1"), true);
  assert.equal(isPropertyName("1score"), false);
  assert.equal(isPropertyName("score.total"), false);
  assert.equal(isPropertyName("score-total"), false);
  assert.equal(isPropertyName(""), false);
});
