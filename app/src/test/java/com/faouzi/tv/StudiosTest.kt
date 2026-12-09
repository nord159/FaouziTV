package com.faouzi.tv

import com.faouzi.tv.data.Studios
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class StudiosTest {
    private val studios = Studios(
        """
        #disney|Disney
        1994|Le Roi lion|The Lion King
        #pixar|Pixar
        2001|Monstres et Cie|Monstres & Cie|Monsters, Inc.
        2020|Soul
        """.trimIndent()
    )

    @Test fun matchesFrenchAndOriginalTitles() {
        assertEquals("disney", studios.studioOf("Le Roi Lion", 1994, false)?.id)
        assertEquals("disney", studios.studioOf("THE LION KING", 0, false)?.id)
        assertEquals("pixar", studios.studioOf("Monstres & Cie", 2001, true)?.id)
        assertEquals("pixar", studios.studioOf("monstres et cie", 0, false)?.id)
    }

    @Test fun yearSeparatesRemakes() {
        // Le Roi lion de 2019 (film en images de synthèse « réalistes ») n'est pas le dessin animé de 1994
        assertNull(studios.studioOf("Le Roi lion", 2019, true))
    }

    @Test fun shortTitlesNeedAnimationCategory() {
        assertNull(studios.studioOf("Soul", 0, false))
        assertEquals("pixar", studios.studioOf("Soul", 0, true)?.id)
    }

    @Test fun bundledListLoads() {
        val f = listOf(File("src/main/assets/studios.txt"), File("app/src/main/assets/studios.txt")).first { it.exists() }
        val s = Studios(f.readText())
        assertEquals(listOf("disney", "pixar", "dreamworks", "illumination", "ghibli", "sony", "bluesky"), s.studios.map { it.id })
        assertEquals("pixar", s.studioOf("Le Monde de Nemo", 2003, true)?.id)
        assertEquals("dreamworks", s.studioOf("Shrek 2", 2004, true)?.id)
        assertEquals("ghibli", s.studioOf("Le Voyage de Chihiro", 2001, true)?.id)
    }
}

class DocThemesTest {
    private fun doc(title: String, plot: String = "") = com.faouzi.tv.data.VodItem(
        com.faouzi.tv.data.ContentType.MOVIE, title.hashCode(), title, null, null, "1", 7.0, 0, "mp4", "Documentaire", plot, "2020",
    )

    @org.junit.Test fun themes() {
        val t = com.faouzi.tv.data.DocThemes
        val alg = doc("La guerre d'Algérie", "Histoire de l'indépendance")
        assertEquals(setOf("maghreb", "histoire"), t.themesOf(alg))
        org.junit.Assert.assertTrue("nature" in t.themesOf(doc("Les lions de la savane")))
        org.junit.Assert.assertTrue(t.themesOf(doc("Un film quelconque")).isEmpty())
        org.junit.Assert.assertNotNull(t.ofTheDay(listOf(alg)))
    }
}
