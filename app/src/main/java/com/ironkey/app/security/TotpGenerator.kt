package com.ironkey.app.security

import android.net.Uri
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

data class TotpConfig(
    val secret: String,
    val issuer: String = "",
    val account: String = "",
    val digits: Int = 6,
    val period: Int = 30,
    val algorithm: String = "SHA1"
)

object TotpGenerator {

    fun generateCode(
        secretBase32: String,
        timeMillis: Long = System.currentTimeMillis(),
        periodSeconds: Int = 30,
        digits: Int = 6,
        algorithm: String = "SHA1"
    ): String {
        val keyBytes = decodeBase32(secretBase32)
        if (keyBytes.isEmpty()) return "------"

        val counter = (timeMillis / 1000L) / periodSeconds.toLong()
        val data = ByteBuffer.allocate(8).putLong(counter).array()

        val hmacAlgo = when (algorithm.uppercase()) {
            "SHA256" -> "HmacSHA256"
            "SHA512" -> "HmacSHA512"
            else -> "HmacSHA1"
        }

        val mac = Mac.getInstance(hmacAlgo)
        mac.init(SecretKeySpec(keyBytes, hmacAlgo))
        val hash = mac.doFinal(data)

        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)

        val mod = 10.0.pow(digits.toDouble()).toInt()
        val otp = binary % mod
        return otp.toString().padStart(digits, '0')
    }

    fun remainingSeconds(timeMillis: Long = System.currentTimeMillis(), periodSeconds: Int = 30): Int {
        val elapsed = ((timeMillis / 1000L) % periodSeconds.toLong()).toInt()
        return periodSeconds - elapsed
    }

    fun parseOtpAuthUri(raw: String): TotpConfig? {
        return try {
            val uri = Uri.parse(raw.trim())
            if (uri.scheme?.lowercase() != "otpauth") return null
            val secret = uri.getQueryParameter("secret")?.trim()?.uppercase() ?: return null
            val pathLabel = uri.path?.removePrefix("/") ?: ""
            val issuerParam = uri.getQueryParameter("issuer") ?: ""
            val parts = pathLabel.split(":", limit = 2)
            val issuer = issuerParam.ifBlank { if (parts.size == 2) parts[0].trim() else "" }
            val account = if (parts.size == 2) parts[1].trim() else pathLabel.trim()
            val digits = uri.getQueryParameter("digits")?.toIntOrNull() ?: 6
            val period = uri.getQueryParameter("period")?.toIntOrNull() ?: 30
            val algo = uri.getQueryParameter("algorithm") ?: "SHA1"
            TotpConfig(
                secret = secret.replace(" ", ""),
                issuer = issuer,
                account = account,
                digits = digits,
                period = period,
                algorithm = algo
            )
        } catch (_: Exception) {
            null
        }
    }

    fun decodeBase32(input: String): ByteArray {
        val clean = input.uppercase().replace("=", "").replace(" ", "").replace("-", "")
        if (clean.isEmpty()) return ByteArray(0)
        val out = ByteArray(clean.length * 5 / 8)
        var buffer = 0
        var bitsLeft = 0
        var count = 0
        for (c in clean) {
            val value = when (c) {
                in 'A'..'Z' -> c - 'A'
                in '2'..'7' -> c - '2' + 26
                else -> continue
            }
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                if (count < out.size) {
                    out[count++] = ((buffer shr (bitsLeft - 8)) and 0xFF).toByte()
                }
                bitsLeft -= 8
            }
        }
        return if (count == out.size) out else out.copyOf(count)
    }
}
