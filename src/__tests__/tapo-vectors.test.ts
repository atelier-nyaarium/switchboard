import fs from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { tapoDecrypt, tapoLoginPlan, tapoSha256Hex, tapoTag } from "../gateway/devices/tapo/crypto.js";
import type { TapoVector } from "../gateway/devices/tapo/vectors.js";

const corpus = JSON.parse(
	fs.readFileSync(path.resolve(import.meta.dirname, "../../tests/fixtures/tapo-transport/vectors.json"), "utf8"),
) as { vectors: TapoVector[] };

describe("the Tapo transport vectors", () => {
	it("hold against the crypto module", () => {
		expect(corpus.vectors.length).toBeGreaterThan(0);
		for (const vector of corpus.vectors) {
			const plan = tapoLoginPlan(vector.password, vector.cnonce, {
				nonce: vector.nonce,
				deviceConfirm: vector.deviceConfirm,
			});
			expect(plan.hashedPassword).toBe(vector.hashedPassword);
			expect(plan.hashedKey).toBe(vector.hashedKey);
			expect(plan.digestPassword).toBe(vector.digestPassword);
			expect(plan.lsk).toBe(vector.lsk);
			expect(plan.ivb).toBe(vector.ivb);
			expect(tapoSha256Hex(vector.password)).toBe(vector.hashedPassword);
			expect(plan.hashedKey + vector.nonce + vector.cnonce).toBe(vector.deviceConfirm);
			expect(
				tapoTag(
					vector.hashedPassword,
					vector.cnonce,
					`{"method":"securePassthrough","params":{"request":"LEpNf4r//Q0pduSN"}}`,
					446,
				),
			).toBe(vector.tag);
			expect(tapoDecrypt(vector.lsk, vector.ivb, vector.cipher)).toBe(vector.plain);
		}
	});
});
