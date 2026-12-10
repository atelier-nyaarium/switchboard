// V3 login and securePassthrough crypto; the phone's twin replays the same vectors.

import { createCipheriv, createDecipheriv, createHash } from "node:crypto";

/** Every hash the camera reads is uppercase hex. */
export function tapoSha256Hex(value: string): string {
	return createHash("sha256").update(value).digest("hex").toUpperCase();
}

export interface TapoChallenge {
	/** The device's nonce, hex. */
	nonce: string;
	/** The device's proof it holds the password. */
	deviceConfirm: string;
}

export interface TapoLoginPlan {
	hashedPassword: string;
	hashedKey: string;
	/** The phase two parameter, verbatim. */
	digestPassword: string;
	/** AES key and IV, hex, 16 bytes each. */
	lsk: string;
	ivb: string;
}

/** V3 login derivations. */
export function tapoLoginPlan(password: string, cnonce: string, challenge: TapoChallenge): TapoLoginPlan {
	const hashedPassword = tapoSha256Hex(password);
	const hashedKey = tapoSha256Hex(`${cnonce}${hashedPassword}${challenge.nonce}`);
	const digestPassword = `${tapoSha256Hex(`${hashedPassword}${cnonce}${challenge.nonce}`)}${cnonce}${challenge.nonce}`;
	return {
		hashedPassword,
		hashedKey,
		digestPassword,
		lsk: tapoSha256Hex(`lsk${cnonce}${challenge.nonce}${hashedKey}`).slice(0, 32),
		ivb: tapoSha256Hex(`ivb${cnonce}${challenge.nonce}${hashedKey}`).slice(0, 32),
	};
}

export function tapoConfirmMatches(plan: TapoLoginPlan, challenge: TapoChallenge, cnonce: string): boolean {
	return plan.hashedKey + challenge.nonce + cnonce === challenge.deviceConfirm;
}

/** The securePassthrough signing header. */
export function tapoTag(hashedPassword: string, cnonce: string, body: string, seq: number): string {
	return tapoSha256Hex(tapoSha256Hex(`${hashedPassword}${cnonce}`) + body + String(seq));
}

export function tapoEncrypt(lsk: string, ivb: string, value: string): string {
	const cipher = createCipheriv("aes-128-cbc", Buffer.from(lsk, "hex"), Buffer.from(ivb, "hex"));
	return Buffer.concat([cipher.update(value, "utf8"), cipher.final()]).toString("base64");
}

export function tapoDecrypt(lsk: string, ivb: string, value: string): string {
	const decipher = createDecipheriv("aes-128-cbc", Buffer.from(lsk, "hex"), Buffer.from(ivb, "hex"));
	return Buffer.concat([decipher.update(Buffer.from(value, "base64")), decipher.final()]).toString("utf8");
}
