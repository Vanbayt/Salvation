package org.akanework.gramophone.logic.utils

object SearchUtils {
    private val cyrillicToLatinPairs = listOf(
        "shch" to "щ", "yo" to "ё", "zh" to "ж", "kh" to "х",
        "ts" to "ц", "ch" to "ч", "sh" to "ш", "yu" to "ю", "ya" to "я",
        "ia" to "ия", "iya" to "ия", "x" to "кс"
    )

    private val latinToCyrillicMap = mapOf(
        'a' to 'а', 'b' to 'б', 'c' to 'к', 'd' to 'д',
        'e' to 'е', 'f' to 'ф', 'g' to 'г', 'h' to 'х',
        'i' to 'и', 'j' to 'й', 'k' to 'к', 'l' to 'л',
        'm' to 'м', 'n' to 'н', 'o' to 'о', 'p' to 'п',
        'q' to 'к', 'r' to 'р', 's' to 'с', 't' to 'т',
        'u' to 'у', 'v' to 'в', 'w' to 'в',
        'y' to 'ы', 'z' to 'з'
    )

    private val specialSynonyms = mapOf(
        "aria" to listOf("ария"),
        "ария" to listOf("aria"),
        "ariya" to listOf("ария", "aria"),
        "bespechnyy" to listOf("беспечный"),
        "angel" to listOf("ангел"),
        "shtil" to listOf("штиль")
    )

    fun normalizeForSearch(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length)
        var lastWasSpace = true
        for (raw in input) {
            when (raw) {
                '\'', '’', '`' -> continue
                'ё', 'Ё' -> {
                    sb.append('е')
                    lastWasSpace = false
                }
                else -> {
                    val ch = raw.lowercaseChar()
                    if (ch.isLetterOrDigit()) {
                        sb.append(ch)
                        lastWasSpace = false
                    } else if (!lastWasSpace) {
                        sb.append(' ')
                        lastWasSpace = true
                    }
                }
            }
        }
        val end = if (sb.isNotEmpty() && sb[sb.length - 1] == ' ') sb.length - 1 else sb.length
        return if (end <= 0) "" else sb.substring(0, end)
    }

    fun transliterateToLatin(input: String): String {
        val s = normalizeForSearch(input)
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when (ch) {
                'а' -> sb.append('a')
                'б' -> sb.append('b')
                'в' -> sb.append('v')
                'г' -> sb.append('g')
                'д' -> sb.append('d')
                'е', 'ё' -> sb.append('e')
                'ж' -> sb.append("zh")
                'з' -> sb.append('z')
                'и' -> sb.append('i')
                'й' -> sb.append('y')
                'к' -> sb.append('k')
                'л' -> sb.append('l')
                'м' -> sb.append('m')
                'н' -> sb.append('n')
                'о' -> sb.append('o')
                'п' -> sb.append('p')
                'р' -> sb.append('r')
                'с' -> sb.append('s')
                'т' -> sb.append('t')
                'у' -> sb.append('u')
                'ф' -> sb.append('f')
                'х' -> sb.append("kh")
                'ц' -> sb.append("ts")
                'ч' -> sb.append("ch")
                'ш' -> sb.append("sh")
                'щ' -> sb.append("shch")
                'ъ', 'ь' -> {}
                'ы' -> sb.append('y')
                'э' -> sb.append('e')
                'ю' -> sb.append("yu")
                'я' -> sb.append("ya")
                else -> sb.append(ch)
            }
        }
        return sb.toString().replace("yy", "y").replace("ij", "i").replace("iy", "i")
    }

    fun transliterateToCyrillic(input: String): String {
        return transliterateToCyrillicInternal(input, softC = false)
    }

    private fun transliterateToCyrillicInternal(input: String, softC: Boolean): String {
        var s = normalizeForSearch(input)
        for ((lat, cyr) in cyrillicToLatinPairs) {
            s = s.replace(lat, cyr)
        }
        val sb = StringBuilder(s.length)
        for (ch in s) {
            val mapped = if (softC && ch == 'c') 'с' else latinToCyrillicMap[ch]
            sb.append(mapped ?: ch)
        }
        return sb.toString().replace('ё', 'е')
    }

    fun prepareQuery(query: String): List<List<String>> {
        val normalized = normalizeForSearch(query)
        if (normalized.isEmpty()) return emptyList()

        return normalized.split(' ')
            .filter { it.isNotEmpty() }
            .map { token ->
                val variants = LinkedHashSet<String>(6)
                variants.add(token)

                val lat = transliterateToLatin(token)
                if (lat.isNotEmpty()) variants.add(lat)

                val cyr = transliterateToCyrillicInternal(token, softC = false)
                if (cyr.isNotEmpty()) variants.add(cyr)

                if (token.contains('c')) {
                    val softCyr = transliterateToCyrillicInternal(token, softC = true)
                    if (softCyr.isNotEmpty()) variants.add(softCyr)
                }

                // Common EN↔RU spelling variants for artist/track searches (e.g. "металлика" -> "metallika" vs "metallica")
                if (lat.contains('k')) {
                    variants.add(lat.replace('k', 'c'))
                }
                if (token.contains('c')) {
                    variants.add(token.replace('c', 'k'))
                }
                if (token.contains("ll")) {
                    variants.add(token.replace("ll", "l"))
                }
                if (lat.contains("ll")) {
                    variants.add(lat.replace("ll", "l"))
                }
                // Russian phonetic vowel variants: 'i'/'y' interchange
                if (cyr.contains('ы')) {
                    variants.add(cyr.replace('ы', 'и'))
                }

                specialSynonyms[token]?.forEach { variants.add(it) }
                variants.toList()
            }
    }

    fun matchesPreparedQuery(
        title: String,
        artist: String,
        album: String?,
        tokenVariants: List<List<String>>
    ): Boolean {
        if (tokenVariants.isEmpty()) return true

        val normTitle = normalizeForSearch(title)
        val normArtist = normalizeForSearch(artist)
        val normAlbum = if (album.isNullOrEmpty()) "" else normalizeForSearch(album)
        val haystack = "$normTitle $normArtist $normAlbum"

        for (variants in tokenVariants) {
            var matched = false
            for (variant in variants) {
                if (variant.isNotEmpty() && haystack.contains(variant)) {
                    matched = true
                    break
                }
            }
            if (!matched) return false
        }
        return true
    }

    fun matchesQuery(title: String, artist: String, album: String?, query: String): Boolean {
        val prepared = prepareQuery(query)
        if (prepared.isEmpty()) return true
        return matchesPreparedQuery(title, artist, album, prepared)
    }
}
