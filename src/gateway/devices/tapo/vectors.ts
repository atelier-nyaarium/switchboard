// Inputs the phone's twin must derive byte for byte.

import { tapoConfirmMatches, tapoDecrypt, tapoEncrypt, tapoLoginPlan, tapoSha256Hex, tapoTag } from "./crypto.js";

const PASSWORD = "TPL075526460603";
const CNONCE = "AD0E189F6E1BA335";
const NONCE = "1F9B3B8F4E4ACD1D";
const BODY = `{"method":"securePassthrough","params":{"request":"LEpNf4r//Q0pduSN"}}`;
const SEQ = 446;
const PLAIN = `{"method":"multipleRequest","params":{"requests":[{"method":"getDeviceInfo","params":{"device_info":{"name":["basic_info"]}}}]}}`;

export interface TapoVector {
	password: string;
	cnonce: string;
	nonce: string;
	hashedPassword: string;
	hashedKey: string;
	digestPassword: string;
	lsk: string;
	ivb: string;
	deviceConfirm: string;
	tag: string;
	plain: string;
	cipher: string;
}

export function tapoVectors(): TapoVector[] {
	const challenge = { nonce: NONCE, deviceConfirm: "" };
	const plan = tapoLoginPlan(PASSWORD, CNONCE, challenge);
	return [
		{
			password: PASSWORD,
			cnonce: CNONCE,
			nonce: NONCE,
			hashedPassword: plan.hashedPassword,
			hashedKey: plan.hashedKey,
			digestPassword: plan.digestPassword,
			lsk: plan.lsk,
			ivb: plan.ivb,
			deviceConfirm: plan.hashedKey + NONCE + CNONCE,
			tag: tapoTag(plan.hashedPassword, CNONCE, BODY, SEQ),
			plain: PLAIN,
			cipher: tapoEncrypt(plan.lsk, plan.ivb, PLAIN),
		},
	];
}

export function tapoVectorsHold(): boolean {
	return tapoVectors().every((vector) => {
		const plan = tapoLoginPlan(vector.password, vector.cnonce, {
			nonce: vector.nonce,
			deviceConfirm: vector.deviceConfirm,
		});
		const confirm = tapoConfirmMatches(
			plan,
			{ nonce: vector.nonce, deviceConfirm: vector.deviceConfirm },
			vector.cnonce,
		);
		return (
			plan.hashedPassword === vector.hashedPassword &&
			plan.hashedKey === vector.hashedKey &&
			plan.digestPassword === vector.digestPassword &&
			plan.lsk === vector.lsk &&
			plan.ivb === vector.ivb &&
			confirm &&
			tapoSha256Hex(vector.password) === vector.hashedPassword &&
			tapoTag(vector.hashedPassword, vector.cnonce, BODY, SEQ) === vector.tag &&
			tapoDecrypt(vector.lsk, vector.ivb, vector.cipher) === vector.plain
		);
	});
}
