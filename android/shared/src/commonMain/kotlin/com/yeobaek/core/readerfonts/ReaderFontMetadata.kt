package com.yeobaek.core.readerfonts

internal fun readerFontDisplayName(file: PickedReaderFont): String {
    val bytes = file.bytes
    if (bytes.size > MAX_READER_FONT_BYTES) throw ReaderFontException(ReaderFontProblem.TOO_LARGE)
    val extension = file.fileName.substringAfterLast('.', "").lowercase()
    if (extension !in setOf("ttf", "otf") || bytes.size < 12) invalidFont()
    val signature = bytes.take(4).map { it.toInt() and 255 }
    if (signature != listOf(0, 1, 0, 0) && signature != listOf(79, 84, 84, 79)) invalidFont()
    fun u16(offset: Int): Int {
        if (offset < 0 || offset > bytes.size - 2) invalidFont()
        return ((bytes[offset].toInt() and 255) shl 8) or (bytes[offset + 1].toInt() and 255)
    }
    fun u32(offset: Int): Int {
        val value = (u16(offset).toLong() shl 16) or u16(offset + 2).toLong()
        if (value > bytes.size) invalidFont()
        return value.toInt()
    }
    val tables = u16(4)
    if (tables !in 1..1024 || 12L + tables * 16L > bytes.size) invalidFont()
    var nameStart = -1
    var nameEnd = -1
    val tags = mutableSetOf<String>()
    repeat(tables) { index ->
        val entry = 12 + index * 16
        val tag = bytes.copyOfRange(entry, entry + 4).decodeToString()
        if (!tags.add(tag)) invalidFont()
        val offset = u32(entry + 8)
        val length = u32(entry + 12)
        if (offset.toLong() + length > bytes.size || offset < 12 + tables * 16) invalidFont()
        if (tag == "name") {
            nameStart = offset
            nameEnd = offset + length
        }
    }
    if (!tags.containsAll(listOf("cmap", "head", "maxp", "name")) ||
        !("glyf" in tags || "CFF " in tags || "CFF2" in tags) ||
        nameEnd - nameStart < 6
    ) {
        invalidFont()
    }
    val count = u16(nameStart + 2)
    val storage = nameStart + u16(nameStart + 4)
    if (nameStart + 6L + count * 12L > nameEnd ||
        storage > nameEnd ||
        storage < nameStart + 6L + count * 12L
    ) {
        invalidFont()
    }
    var bestName: String? = null
    var bestScore = -1
    repeat(count) { index ->
        val record = nameStart + 6 + index * 12
        val platform = u16(record)
        val language = u16(record + 4)
        val nameId = u16(record + 6)
        val length = u16(record + 8)
        val start = storage.toLong() + u16(record + 10)
        if (start + length > nameEnd || nameId !in setOf(1, 4) || length == 0) return@repeat
        val score = (if (nameId == 4) 10 else 0) +
            (if (platform == 3) 4 else 0) +
            (if (language == 0x412) 2 else 0)
        if (score <= bestScore) return@repeat
        val raw = bytes.copyOfRange(start.toInt(), start.toInt() + length)
        val text = when (platform) {
            0, 3 -> {
                if (raw.size % 2 != 0) return@repeat
                CharArray(raw.size / 2) {
                    ((raw[it * 2].toInt() and 255) * 256 + (raw[it * 2 + 1].toInt() and 255)).toChar()
                }
                    .concatToString()
            }

            1 -> raw.decodeToString()

            else -> return@repeat
        }.filterNot { it.isISOControl() }.trim().take(128)
        if (text.isNotEmpty()) {
            bestName = text
            bestScore = score
        }
    }
    return bestName ?: file.fileName.substringBeforeLast('.').take(128)
}

private fun invalidFont(): Nothing = throw ReaderFontException(ReaderFontProblem.INVALID_FILE)
