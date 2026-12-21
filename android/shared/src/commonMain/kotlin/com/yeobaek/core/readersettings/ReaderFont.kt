package com.yeobaek.core.readersettings

sealed interface ReaderFont {
    val key: String

    enum class BuiltIn(override val key: String) : ReaderFont {
        SYSTEM("system"),
        RIDIBATANG("ridibatang"),
        IROPKE_BATANG("iropke_batang"),
        GOWUN_BATANG("gowun_batang"),
        GOWUN_DODUM("gowun_dodum"),
    }

    data class Added(val id: String) : ReaderFont {
        init {
            require(id.matches(Regex("[0-9a-f]{64}")))
        }

        override val key: String get() = "custom:$id"
    }

    companion object {
        val Default: BuiltIn = BuiltIn.GOWUN_DODUM

        fun fromStored(key: String?): ReaderFont {
            BuiltIn.entries.firstOrNull { it.key == key }?.let { return it }
            val id = key?.takeIf { it.startsWith("custom:") }?.removePrefix("custom:")
            return if (id != null && id.matches(Regex("[0-9a-f]{64}"))) Added(id) else Default
        }
    }
}
