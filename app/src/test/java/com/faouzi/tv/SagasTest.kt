package com.faouzi.tv

import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.Sagas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SagasTest {
    private val sagas = Sagas(listOf(File("src/main/assets/sagas.txt"), File("app/src/main/assets/sagas.txt")).first { it.exists() }.readText())

    @Test fun bundledListLoads() {
        assertTrue(sagas.sagas.size >= 20)
        assertTrue(sagas.sagas.none { it.id.contains(' ') || it.parts.isEmpty() })
        assertTrue(sagas.sagas.all { it.tab == "kids" || it.tab == "manga" })
        val db = sagas.byId("dragonball")!!
        assertEquals(listOf("Dragon Ball", "Dragon Ball Z", "Dragon Ball Daima", "Dragon Ball Super"), db.parts.take(4).map { it.title })
    }

    @Test fun findsPartsInOrder() {
        assertEquals("dragonball" to 0, sagas.find(ContentType.SERIES, "Dragon Ball", 1986)?.let { it.first.id to it.second })
        assertEquals(1, sagas.find(ContentType.SERIES, "DRAGON BALL Z", 0)?.second)
        assertEquals("naruto" to 1, sagas.find(ContentType.SERIES, "Naruto Shippuden", 2007)?.let { it.first.id to it.second })
        assertEquals("starwars", sagas.find(ContentType.MOVIE, "Star Wars : Épisode IV - Un nouvel espoir", 1977)?.first?.id)
        assertEquals("shrek", sagas.find(ContentType.MOVIE, "Shrek 2", 2004)?.first?.id)
    }

    @Test fun typeAndYearMatter() {
        // « The Clone Wars » : la série est dans la saga, pas le film de 2008 (même titre, autre type) — et inversement
        assertEquals(ContentType.SERIES, sagas.find(ContentType.SERIES, "Star Wars: The Clone Wars", 2008)?.first?.parts?.get(2)?.type)
        assertNull(sagas.find(ContentType.MOVIE, "Star Wars: The Clone Wars", 2008))
        // Dragons (2025, film en prises de vue réelles) n'est pas le dessin animé de 2010
        assertNull(sagas.find(ContentType.MOVIE, "Dragons", 2025))
        assertNull(sagas.find(ContentType.MOVIE, "Titanic", 1997))
    }
}
