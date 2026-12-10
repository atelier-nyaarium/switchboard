package com.atelier_nyaarium.switchboard

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Twin of src/gateway/devices/tapo/crypto.ts. */
object TapoCrypto {
	private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

	private fun bytes(hex: String): ByteArray = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

	/** Every hash the camera reads is uppercase hex. */
	fun sha256Hex(value: String): String =
		hex(MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))).uppercase()

	data class LoginPlan(
		val hashedPassword: String,
		val hashedKey: String,
		val digestPassword: String,
		val lsk: String,
		val ivb: String,
	)

	/** V3 login derivations. */
	fun loginPlan(password: String, cnonce: String, nonce: String): LoginPlan = loginPlanOfHash(sha256Hex(password), cnonce, nonce)

	/** Everything derives from the password's hash. */
	fun loginPlanOfHash(hashedPassword: String, cnonce: String, nonce: String): LoginPlan {
		val hashedKey = sha256Hex("$cnonce$hashedPassword$nonce")
		val digestPassword = "${sha256Hex("$hashedPassword$cnonce$nonce")}$cnonce$nonce"
		return LoginPlan(
			hashedPassword,
			hashedKey,
			digestPassword,
			sha256Hex("lsk$cnonce$nonce$hashedKey").substring(0, 32),
			sha256Hex("ivb$cnonce$nonce$hashedKey").substring(0, 32),
		)
	}

	/** The device's confirm proves it holds the password. */
	fun confirmMatches(plan: LoginPlan, nonce: String, cnonce: String, deviceConfirm: String): Boolean =
		plan.hashedKey + nonce + cnonce == deviceConfirm

	/** The securePassthrough signing header. */
	fun tag(hashedPassword: String, cnonce: String, body: String, seq: Int): String =
		sha256Hex(sha256Hex("$hashedPassword$cnonce") + body + seq.toString())

	fun encrypt(lsk: String, ivb: String, value: String): String {
		val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
		cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(bytes(lsk), "AES"), IvParameterSpec(bytes(ivb)))
		return java.util.Base64.getEncoder().encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)))
	}

	fun decrypt(lsk: String, ivb: String, value: String): String {
		val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
		cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(bytes(lsk), "AES"), IvParameterSpec(bytes(ivb)))
		return String(cipher.doFinal(java.util.Base64.getDecoder().decode(value)), Charsets.UTF_8)
	}
}
