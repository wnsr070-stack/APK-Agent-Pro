package com.example.core

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.CRC32

object HashUtils {

    fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).toHex()
    }

    fun sha256(text: String): String = sha256(text.toByteArray(Charsets.UTF_8))

    fun sha256(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            updateDigest(digest, input)
        }
        return digest.digest().toHex()
    }

    fun sha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        updateDigest(digest, input)
        return digest.digest().toHex()
    }

    fun md5(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("MD5")
        return digest.digest(bytes).toHex()
    }

    fun crc32Hex(bytes: ByteArray): String {
        val crc = CRC32()
        crc.update(bytes)
        return "%08X".format(crc.value)
    }

    fun formatHexDump(bytes: ByteArray, maxBytes: Int = 512, baseOffset: Int = 0): String {
        val limit = minOf(bytes.size, maxBytes)
        val sb = StringBuilder()
        var i = 0
        while (i < limit) {
            sb.append("%08X  ".format(baseOffset + i))
            val lineEnd = minOf(i + 16, limit)
            for (j in i until i + 16) {
                if (j < lineEnd) {
                    sb.append("%02X ".format(bytes[j]))
                } else {
                    sb.append("   ")
                }
                if (j == i + 7) sb.append(" ")
            }
            sb.append(" |")
            for (j in i until lineEnd) {
                val c = bytes[j].toInt() and 0xFF
                sb.append(if (c in 32..126) c.toChar() else '.')
            }
            sb.append("|\n")
            i += 16
        }
        if (bytes.size > maxBytes) {
            sb.append("... (${bytes.size - maxBytes} more bytes truncated)")
        }
        return sb.toString().trimEnd()
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 0) return "—"
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
            bytes < 1024L * 1024L * 1024L -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
            else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }

    private fun updateDigest(digest: MessageDigest, input: InputStream) {
        val buffer = ByteArray(8192)
        var read: Int
        while (input.read(buffer).also { read = it } != -1) {
            digest.update(buffer, 0, read)
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
