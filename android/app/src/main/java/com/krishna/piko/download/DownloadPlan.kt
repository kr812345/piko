package com.krishna.piko.download

internal enum class WriteMode { FROM_START, APPEND, RESTART }

internal data class ByteRange(val start: Long, val endInclusive: Long)

internal fun parseContentRange(header: String?): ByteRange? {
    if (header.isNullOrBlank()) return null
    val match = Regex("""bytes\s+(\d+)-(\d+)""", RegexOption.IGNORE_CASE).find(header) ?: return null
    val start = match.groupValues[1].toLongOrNull() ?: return null
    val end = match.groupValues[2].toLongOrNull() ?: return null
    if (end < start) return null
    return ByteRange(start, end)
}

/**
 * A resume is appended only when the server confirms the body starts at the
 * bytes already on disk. A full 200, or a 206 that is actually the whole file,
 * replaces from the start. Anything else is discarded and the download starts over.
 */
internal fun chooseWrite(code: Int, offset: Long, range: ByteRange?, fileBytes: Long): WriteMode {
    if (offset <= 0L) return WriteMode.FROM_START
    if (code == 206 && range != null && range.start == offset) return WriteMode.APPEND
    if (code == 200) return WriteMode.FROM_START
    if (code == 206 && range != null && range.start == 0L && range.endInclusive + 1L == fileBytes) {
        return WriteMode.FROM_START
    }
    return WriteMode.RESTART
}
