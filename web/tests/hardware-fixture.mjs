import fs from "node:fs";

const hardware = JSON.parse(
  fs.readFileSync(new URL("../leaderboards.json", import.meta.url), "utf8"),
).hardware;

export function hardwareFixture() {
  if (!hardware) {
    throw new Error("web/leaderboards.json does not contain a hardware catalog");
  }
  return structuredClone(hardware);
}
