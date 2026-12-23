package hk.nullmessage.push

object MessageType {
    const val PUSH = 0
    const val ACK = 1
    const val NACK = 2
    const val REGISTER = 3
    const val REGISTER_RESULT = 4
    const val SUBSCRIBE = 5
    const val COMMAND = 6
    const val ERROR = 7
}

data class Frame(val type: Int, val format: Int, val messageId: Long?, val payload: ByteArray)

private data class Varint(val value: Long, val offset: Int)

fun encodeVarint(input: Long): ByteArray {
    require(input >= 0)
    var value = input
    val bytes = ArrayList<Byte>()
    do {
        var byte = (value and 0x7f).toInt()
        value = value ushr 7
        if (value != 0L) byte = byte or 0x80
        bytes.add(byte.toByte())
    } while (value != 0L)
    return bytes.toByteArray()
}

private fun decodeVarint(bytes: ByteArray, offset: Int): Varint {
    var value = 0L
    var shift = 0
    for (index in offset until minOf(bytes.size, offset + 10)) {
        val byte = bytes[index].toInt() and 0xff
        value = value or ((byte and 0x7f).toLong() shl shift)
        if (byte and 0x80 == 0) return Varint(value, index + 1)
        shift += 7
    }
    throw IllegalArgumentException("Invalid varint")
}

fun encodeFrame(type: Int, payload: ByteArray = byteArrayOf(), format: Int = 0, messageId: Long? = null): ByteArray {
    val reliable = messageId != null
    val header = (type shl 3) or (if (reliable) 4 else 0) or format
    val id = if (reliable) encodeVarint(messageId!!) else byteArrayOf()
    return byteArrayOf(header.toByte()) + id + payload
}

fun decodeFrame(bytes: ByteArray): Frame {
    require(bytes.isNotEmpty()) { "Empty frame" }
    val header = bytes[0].toInt() and 0xff
    val type = (header ushr 3) and 7
    val reliable = header and 4 != 0
    var messageId: Long? = null
    var offset = 1
    if (reliable || type == MessageType.ACK || type == MessageType.NACK) {
        val decoded = decodeVarint(bytes, offset)
        messageId = decoded.value
        offset = decoded.offset
    }
    return Frame(type, header and 3, messageId, bytes.copyOfRange(offset, bytes.size))
}

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

fun ByteArray.toUtf8(): String = String(this, Charsets.UTF_8)
