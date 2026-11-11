const dgram = require("dgram");
const fs = require("fs");
const path = require("path");

const GROUP = "239.255.67.83";
const PORT = 25585;
const OVERRIDES_FILE = path.join(".stc", "overrides.json");
const OUTPUT_WORLD_KEY = "build.watch.outputWorldDir";

function parseAnnouncement(message) {
  let parsed;
  try {
    parsed = JSON.parse(message.toString("utf8"));
  } catch (error) {
    return undefined;
  }
  if (!parsed || parsed.type !== "storyteller.world") {
    return undefined;
  }
  for (const key of ["worldName", "worldPath", "gameVersion"]) {
    if (typeof parsed[key] !== "string" || parsed[key] === "") {
      return undefined;
    }
  }
  return {
    worldName: parsed.worldName,
    worldPath: parsed.worldPath,
    gameVersion: parsed.gameVersion,
  };
}

function createWorldBroadcastListener(onWorld, onError) {
  const socket = dgram.createSocket({ type: "udp4", reuseAddr: true });
  let closed = false;
  socket.on("message", (message) => {
    const announcement = parseAnnouncement(message);
    if (announcement) {
      onWorld(announcement);
    }
  });
  socket.on("error", (error) => onError(error));
  socket.bind(PORT, () => {
    try {
      socket.addMembership(GROUP, "127.0.0.1");
    } catch (error) {
      onError(error);
    }
  });
  return {
    close() {
      if (closed) {
        return;
      }
      closed = true;
      try {
        socket.close();
      } catch (error) {
        if (error.code !== "ERR_SOCKET_DGRAM_NOT_RUNNING") {
          throw error;
        }
      }
    },
  };
}

function writeWorldDeployment(root, worldPath) {
  const file = path.join(root, OVERRIDES_FILE);
  let values = {};
  let content;
  try {
    content = fs.readFileSync(file, "utf8");
  } catch (error) {
    if (error.code !== "ENOENT") {
      throw new Error(`cannot read ${file}: ${error.message}`);
    }
  }
  if (content !== undefined) {
    let parsed;
    try {
      parsed = JSON.parse(content);
    } catch (error) {
      throw new Error(`cannot parse ${file}: ${error.message}`);
    }
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      throw new Error(`${file} must contain a JSON object`);
    }
    values = parsed;
  }
  const relative = path.relative(root, worldPath);
  values[OUTPUT_WORLD_KEY] = relative === "" ? worldPath : relative;
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, `${JSON.stringify(values, null, 2)}\n`);
  return file;
}

module.exports = { parseAnnouncement, createWorldBroadcastListener, writeWorldDeployment };
