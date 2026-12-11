package com.faouzi.tv

import com.faouzi.tv.data.Marvel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MarvelTest {
    private val marvel = Marvel(listOf(File("src/main/assets/marvel.txt"), File("app/src/main/assets/marvel.txt")).first { it.exists() }.readText())

    @Test fun recognisesFrenchAndOriginalTitles() {
        assertTrue(marvel.isMarvel("Avengers : Endgame", 2019, false, "Films Action"))
        assertTrue(marvel.isMarvel("AVENGERS ENDGAME", 0, false, null))
        assertTrue(marvel.isMarvel("Les Gardiens de la Galaxie Vol. 2", 2017, false, null))
        assertTrue(marvel.isMarvel("Spider-Man: No Way Home", 2021, false, null))
        assertTrue(marvel.isMarvel("Thor", 2011, false, null))
        assertTrue(marvel.isMarvel("Loki", 0, true, "Séries Disney+"))
        assertTrue(marvel.isMarvel("Captain Marvel", 0, false, null))
    }

    @Test fun providerMarvelCategoryCounts() {
        assertTrue(marvel.isMarvel("Un titre inconnu", 2020, false, "FR - MARVEL"))
        assertFalse(marvel.isMarvel("Batman Begins", 2005, false, "Marvel & DC"))
    }

    @Test fun avoidsHomonyms() {
        // « Thor » sans année : trop court pour être sûr (film) ; mauvaise année : autre film
        assertFalse(marvel.isMarvel("Thor", 0, false, null))
        assertFalse(marvel.isMarvel("Venom", 1981, false, null))
        assertFalse(marvel.isMarvel("Titanic", 1997, false, "Films"))
        assertFalse(marvel.isMarvel("Marvelous Mrs Maisel", 2017, true, null))
    }
}
