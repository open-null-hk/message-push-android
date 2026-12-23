package hk.nullmessage.push

import android.content.Context
import java.security.SecureRandom

class DeviceCredentials(context: Context) {
    private val preferences = context.getSharedPreferences("device", Context.MODE_PRIVATE)

    fun registrationPayload(): ByteArray {
        val deviceId = preferences.getString("deviceId", null)
        return if (deviceId != null) {
            val keyVersion = preferences.getInt("keyVersion", 1)
            val proof = preferences.getString("proof", null)!!.hexToBytes()
            byteArrayOf(keyVersion.toByte()) + deviceId.hexToBytes() + proof
        } else {
            preferences.getString("nonce", null)?.hexToBytes() ?: createNonce()
        }
    }

    fun save(keyVersion: Int, deviceId: ByteArray, proof: ByteArray) {
        preferences.edit()
            .putInt("keyVersion", keyVersion)
            .putString("deviceId", deviceId.toHex())
            .putString("proof", proof.toHex())
            .apply()
    }

    fun deviceId(): String? = preferences.getString("deviceId", null)

    private fun createNonce(): ByteArray {
        val nonce = ByteArray(16)
        SecureRandom().nextBytes(nonce)
        preferences.edit().putString("nonce", nonce.toHex()).apply()
        return nonce
    }
}

private fun String.hexToBytes(): ByteArray {
    check(length % 2 == 0) { "Invalid hex" }
    return ByteArray(length / 2) { index -> substring(index * 2, index * 2 + 2).toInt(16).toByte() }
}
