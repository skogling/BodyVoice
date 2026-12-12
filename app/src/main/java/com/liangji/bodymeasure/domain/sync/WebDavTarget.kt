package com.liangji.bodymeasure.domain.sync

object WebDavTarget {
    private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    fun isPlainHttp(endpoint: String): Boolean = endpoint.trim().startsWith("http://", ignoreCase = true)

    fun resolve(endpoint: String, fileName: String): String? {
        val trimmed = endpoint.trim()
        val scheme = when {
            trimmed.startsWith("https://", ignoreCase = true) -> "https://"
            trimmed.startsWith("http://", ignoreCase = true) -> "http://"
            else -> null
        } ?: return null

        val afterScheme = trimmed.substring(scheme.length)
        val slash = afterScheme.indexOf('/')
        val host = if (slash >= 0) afterScheme.substring(0, slash) else afterScheme
        if (host.isEmpty() || host.any { it.isWhitespace() || it == '@' }) return null

        val path = if (slash >= 0) afterScheme.substring(slash + 1) else ""
        val segments = (path.split('/') + fileName.trim())
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map(::encodeSegment)
        if (segments.isEmpty()) return null
        return "$scheme$host/${segments.joinToString("/")}"
    }

    private fun encodeSegment(segment: String): String = buildString {
        segment.toByteArray(Charsets.UTF_8).forEach { byte ->
            val char = byte.toInt() and 0xFF
            if (char.toChar() in UNRESERVED) {
                append(char.toChar())
            } else {
                append('%')
                append(HEX_DIGITS[char shr 4])
                append(HEX_DIGITS[char and 0x0F])
            }
        }
    }

    private const val HEX_DIGITS = "0123456789ABCDEF"
}
