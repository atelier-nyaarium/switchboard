// Tapo transport vectors from the Gateway's crypto, replayed by the phone's twin.

import fs from "node:fs";
import path from "node:path";
import { tapoVectors, tapoVectorsHold } from "../src/gateway/devices/tapo/vectors.js";

if (!tapoVectorsHold()) throw new Error("tapo vectors do not hold");

const output = path.resolve(import.meta.dirname, "../tests/fixtures/tapo-transport/vectors.json");
fs.mkdirSync(path.dirname(output), { recursive: true });
fs.writeFileSync(output, `${JSON.stringify({ vectors: tapoVectors() }, null, "\t")}\n`);
