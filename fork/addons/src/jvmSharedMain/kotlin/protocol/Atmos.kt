package org.simpmusic.fork.addons.protocol

/** How addons spell a Dolby Atmos mix, on rows and stream answers alike (rulebook §3, §3a). */
internal object Atmos {
    private val WORDS = Regex("atmos|dolby|eac3[_-]?joc|ec-?3", RegexOption.IGNORE_CASE)
    private val BARE_CODEC = Regex("eac3|ec-?3|ac-?4", RegexOption.IGNORE_CASE)

    fun isNamedIn(texts: List<String>): Boolean = texts.any { WORDS.containsMatchIn(it) }

    /** A codec that alone means Atmos, in the answer to an Atmos row. */
    fun isAtmosCodec(codec: String): Boolean = BARE_CODEC.matches(codec.trim())
}
