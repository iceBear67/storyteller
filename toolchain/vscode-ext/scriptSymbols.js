const PLAYER_STATE = "state";
const GLOBAL_STATE = "globalState";
const SYMBOL_TYPES = new Set(["boolean", "number", "string", "any"]);
const DOT_ACCESS = /(?:^|[^\w$.])(globalState|state)\??\.([\w$]*)$/;
const BRACKET_ACCESS = /(?:^|[^\w$.])(globalState|state)\[\s*(["'])([^"'\r\n]*)$/;
const PROPERTY_NAME = /^[A-Za-z_$][A-Za-z0-9_$]*$/;

function memberAccessAt(text) {
  const bracket = BRACKET_ACCESS.exec(text);
  if (bracket) {
    return { scope: bracket[1], prefix: bracket[3], quote: bracket[2] };
  }
  const dot = DOT_ACCESS.exec(text);
  if (dot) {
    return { scope: dot[1], prefix: dot[2], quote: undefined };
  }
  return undefined;
}

function isPropertyName(name) {
  return PROPERTY_NAME.test(name);
}

function stateMembers(response, scope) {
  if (scope !== PLAYER_STATE && scope !== GLOBAL_STATE) {
    throw new Error(`unknown state scope: ${scope}`);
  }
  if (!response || typeof response !== "object") {
    throw new Error("invalid state symbol response");
  }
  const values = scope === GLOBAL_STATE ? response.global : response.player;
  if (!Array.isArray(values)) {
    throw new Error("invalid state symbol response");
  }
  const seen = new Set();
  const members = [];
  for (const value of values) {
    if (!value || typeof value.name !== "string" || !SYMBOL_TYPES.has(value.type)) {
      throw new Error("invalid state symbol");
    }
    if (seen.has(value.name)) {
      continue;
    }
    seen.add(value.name);
    members.push({ name: value.name, type: value.type });
  }
  return members;
}

module.exports = { memberAccessAt, isPropertyName, stateMembers };
