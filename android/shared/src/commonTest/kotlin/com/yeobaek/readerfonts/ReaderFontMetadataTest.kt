package com.yeobaek.core.readerfonts

import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderFontMetadataTest {
    @Test
    fun aHigherPriorityNameCanReplaceAnEarlierUsableName() {
        val family = Name("family", platform = 0, language = 0, nameId = 1)
        assertEquals("family", readerFontDisplayName(PickedReaderFont("book.ttf", fontWithNames(listOf(family)))))
        val bytes = fontWithNames(
            listOf(
                family,
                Name("English full name", language = 0),
                Name("한글 전체 이름"),
            ),
        )
        assertEquals("한글 전체 이름", readerFontDisplayName(PickedReaderFont("book.ttf", bytes)))
    }

    @Test
    fun equallyRankedNamesKeepTheFirstUsableName() {
        val bytes = fontWithNames(listOf(Name("첫 번째 이름"), Name("두 번째 이름")))
        assertEquals("첫 번째 이름", readerFontDisplayName(PickedReaderFont("book.ttf", bytes)))
    }

    @Test
    fun aBlankHigherPriorityNameDoesNotHideAUsableLowerPriorityName() {
        val bytes = fontWithNames(
            listOf(
                Name("\u0000\t \n"),
                Name(" 유효한 이름 ", platform = 0, language = 0),
            ),
        )
        assertEquals("유효한 이름", readerFontDisplayName(PickedReaderFont("book.ttf", bytes)))
    }

    @Test
    fun anUnsupportedHigherPriorityNameDoesNotHideAUsableLowerPriorityName() {
        val bytes = fontWithNames(
            listOf(
                Name("unsupported", platform = 42),
                Name("family", language = 0, nameId = 1),
            ),
        )
        assertEquals("family", readerFontDisplayName(PickedReaderFont("book.ttf", bytes)))
    }

    @Test
    fun aFileWithNoUsableNameUsesItsBasename() {
        for (names in listOf(emptyList(), listOf(Name("\t\u0000 ")), listOf(Name("ignored", platform = 42)))) {
            val bytes = fontWithNames(names)
            assertEquals("my.font", readerFontDisplayName(PickedReaderFont("my.font.otf", bytes)))
        }
    }

    @Test
    fun repeatedLongNameReferencesKeepTheBestName() {
        val longName = "x".repeat(32_767)
        val names = listOf(Name("선택할 이름")) + List(5_459) { Name(longName, language = 0) }
        val bytes = fontWithNames(names)
        assertEquals("선택할 이름", readerFontDisplayName(PickedReaderFont("book.ttf", bytes)))
    }

    private data class Name(
        val text: String,
        val platform: Int = 3,
        val language: Int = 0x412,
        val nameId: Int = 4,
    )

    private fun fontWithNames(names: List<Name>): ByteArray {
        val nameStart = 156
        val storage = 6 + names.size * 12
        val strings = names.map { it.platform to it.text }.distinct().associateWith { (platform, text) ->
            if (platform == 1) {
                text.encodeToByteArray()
            } else {
                text.flatMap {
                    listOf((it.code ushr 8).toByte(), it.code.toByte())
                }.toByteArray()
            }
        }
        val bytes = validFontBytes().copyOf(nameStart + storage + strings.values.sumOf { it.size })
        fun u16(offset: Int, value: Int) {
            require(value in 0..65535)
            bytes[offset] = (value ushr 8).toByte()
            bytes[offset + 1] = value.toByte()
        }
        val nameLength = bytes.size - nameStart
        u16(88, nameLength ushr 16)
        u16(90, nameLength and 65535)
        u16(nameStart + 2, names.size)
        u16(nameStart + 4, storage)
        var nextOffset = 0
        val offsets = strings.mapValues { (_, text) ->
            nextOffset.also {
                text.copyInto(bytes, nameStart + storage + it)
                nextOffset += text.size
            }
        }
        names.forEachIndexed { index, name ->
            val record = nameStart + 6 + index * 12
            val key = name.platform to name.text
            u16(record, name.platform)
            u16(record + 2, if (name.platform == 3) 1 else 0)
            u16(record + 4, name.language)
            u16(record + 6, name.nameId)
            u16(record + 8, strings.getValue(key).size)
            u16(record + 10, offsets.getValue(key))
        }
        return bytes
    }
}
