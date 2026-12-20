package org.akanework.gramophone.logic.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchUtilsTest {

    @Test
    fun matchesMultiWordCrossFieldQuery() {
        assertTrue(
            SearchUtils.matchesQuery(
                title = "Fear of the Dark",
                artist = "Iron Maiden",
                album = "Fear of the Dark",
                query = "iron fear"
            )
        )
        assertTrue(
            SearchUtils.matchesQuery(
                title = "Master of Puppets",
                artist = "Metallica",
                album = "Master of Puppets",
                query = "puppets metallica"
            )
        )
    }

    @Test
    fun matchesRussianAndEnglishTransliteration() {
        assertTrue(
            SearchUtils.matchesQuery(
                title = "Master of Puppets",
                artist = "Metallica",
                album = "Master of Puppets",
                query = "металлика мастер"
            )
        )
        assertTrue(
            SearchUtils.matchesQuery(
                title = "Штиль",
                artist = "Ария",
                album = "Химера",
                query = "ariya shtil"
            )
        )
        assertTrue(
            SearchUtils.matchesQuery(
                title = "Штиль",
                artist = "Ария",
                album = "Химера",
                query = "aria"
            )
        )
    }

    @Test
    fun matchesApostrophesAndPunctuationNormalization() {
        assertTrue(
            SearchUtils.matchesQuery(
                title = "Don't Tread on Me",
                artist = "Metallica",
                album = "Metallica",
                query = "dont tread"
            )
        )
        assertTrue(
            SearchUtils.matchesQuery(
                title = "Welcome to the Jungle",
                artist = "Guns N' Roses",
                album = "Appetite for Destruction",
                query = "guns n roses"
            )
        )
        assertTrue(
            SearchUtils.matchesQuery(
                title = "Blackwater Park",
                artist = "Opeth",
                album = "Blackwater Park",
                query = "opeth-blackwater"
            )
        )
    }

    @Test
    fun matchesYoAndYeEquivalence() {
        assertTrue(
            SearchUtils.matchesQuery(
                title = "Чёрный ворон",
                artist = "Народная",
                album = null,
                query = "черный"
            )
        )
        assertTrue(
            SearchUtils.matchesQuery(
                title = "Черный альбом",
                artist = "Кино",
                album = "Чёрный альбом",
                query = "чёрный"
            )
        )
    }

    @Test
    fun rejectsNonMatchingQueries() {
        assertFalse(
            SearchUtils.matchesQuery(
                title = "Fear of the Dark",
                artist = "Iron Maiden",
                album = "Fear of the Dark",
                query = "iron metallica"
            )
        )
        assertFalse(
            SearchUtils.matchesQuery(
                title = "Blackwater Park",
                artist = "Opeth",
                album = "Blackwater Park",
                query = "behemoth"
            )
        )
    }
}
