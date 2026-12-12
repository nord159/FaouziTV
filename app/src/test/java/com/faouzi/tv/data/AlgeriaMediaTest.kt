package com.faouzi.tv.data

import org.junit.Assert.*
import org.junit.Test

class AlgeriaMediaTest {
    @Test fun territoryMatchingReallyChecksWords() {
        assertTrue(AlgeriaMedia.related("L’Algérie vue du ciel", ""))
        assertTrue(AlgeriaMedia.related("Visages du désert", "Escales à Ghardaïa et à Tamanrasset."))
        assertTrue(AlgeriaMedia.related("Un voyage", "Une promenade en Algérie."))
        assertFalse(AlgeriaMedia.related("Orang-outans", "Une aventure au Sahara."))
        assertFalse(AlgeriaMedia.related("Lunettes orange", "Des portraits de New York."))
    }
    @Test fun fixedVideoLinksAreUniqueAndWellFormed() {
        val ids = AlgeriaMedia.youtube.map { it.youtubeId }
        assertEquals(12, ids.toSet().size)
        assertTrue(ids.all { it.matches(Regex("[A-Za-z0-9_-]{11}")) })
    }
}
