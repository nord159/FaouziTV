package com.faouzi.tv

import android.app.Application
import com.faouzi.tv.data.Catalog
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.Credentials
import com.faouzi.tv.data.UserStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Catalogue chargé depuis des réponses Xtream enregistrées : rangement des chaînes (TNT, doublons HD/FHD, favoris)
 * et recherche (accents, fautes de frappe, catégories masquées, une seule version par titre).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CatalogTest {
    private lateinit var app: Application
    private lateinit var store: UserStore
    private lateinit var catalog: Catalog

    @Before fun setUp() {
        // Le catalogue repasse sur le fil principal pour publier ses listes : ici, tout de suite
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = RuntimeEnvironment.getApplication()
        store = UserStore(app)
        catalog = Catalog(app, store)
        catalog.setCredentials(Credentials("http://exemple.invalid", "u", "p"))
    }

    @After fun tearDown() { Dispatchers.resetMain() }

    private fun write(name: String, json: String) {
        File(app.filesDir, "catalog").apply { mkdirs() }.resolve("$name.json").writeText(json)
    }

    private fun loadSample() {
        write("get_live_categories", """[
            {"category_id":"1","category_name":"FR| TNT"},{"category_id":"2","category_name":"FR| INFO"},
            {"category_id":"3","category_name":"UK| SPORTS"},{"category_id":"4","category_name":"FR| ADULTES XXX"}]""")
        // Ordre du fournisseur volontairement mélangé, TF1 en 3 versions, un identifiant en double
        write("get_live_streams", """[
            {"num":30,"name":"M6","stream_id":6,"category_id":"1"},
            {"num":50,"name":"FR: TF1 HD","stream_id":1,"category_id":"1"},
            {"num":51,"name":"TF1 FHD","stream_id":2,"category_id":"1"},
            {"num":52,"name":"TF1","stream_id":8,"category_id":"1"},
            {"num":40,"name":"FRANCE 2","stream_id":3,"category_id":"1"},
            {"num":20,"name":"BFM TV","stream_id":4,"category_id":"2"},
            {"num":10,"name":"Sky Sports Main Event","stream_id":5,"category_id":"3"},
            {"num":60,"name":"W9","stream_id":7,"category_id":"1"},
            {"num":61,"name":"M6 doublon","stream_id":6,"category_id":"1"},
            {"num":70,"name":"Chaîne X","stream_id":9,"category_id":"4"},
            {"num":0,"name":"","stream_id":10,"category_id":"1"}]""")
        write("get_vod_categories", """[
            {"category_id":"10","category_name":"FR| ACTION"},{"category_id":"11","category_name":"FR| COMEDIE"},
            {"category_id":"12","category_name":"EN| ACTION"}]""")
        write("get_vod_streams", """[
            {"stream_id":101,"name":"Spider-Man: No Way Home (2021)","category_id":"10","added":"1000","rating":"7"},
            {"stream_id":102,"name":"Spider-Man: No Way Home","category_id":"12","added":"3000","rating":"8"},
            {"stream_id":103,"name":"Le Dîner de cons","category_id":"11","added":"2000","rating":"9"},
            {"stream_id":104,"name":"Interstellar","category_id":"10","added":"500","rating":"8.6"},
            {"stream_id":101,"name":"Doublon","category_id":"10"}]""")
        write("get_series_categories", """[{"category_id":"20","category_name":"FR| SERIES"}]""")
        write("get_series", """[{"series_id":201,"name":"Lupin","category_id":"20","last_modified":"100"}]""")
        runBlocking { catalog.load() }
    }

    @Test fun catalogueVideOuAbsentNePlantePas() {
        runBlocking { catalog.load() }
        assertTrue(catalog.channels.isEmpty()); assertTrue(catalog.movies.isEmpty())
        assertTrue(catalog.frenchChannelsSorted().isEmpty())
        assertEquals(0, catalog.search("tf1").first.size)
        write("get_live_streams", "<html>Erreur 502</html>")
        write("get_vod_streams", """[{"stream_id":1,"name":"coupé""")
        runBlocking { catalog.load() }
        assertTrue(catalog.channels.isEmpty())
    }

    @Test fun doublonsSupprimes() {
        loadSample()
        assertEquals(catalog.channels.map { it.id }.distinct(), catalog.channels.map { it.id })
        assertEquals(4, catalog.movies.size)
    }

    @Test fun chainesRangeesDansLOrdreTnt() {
        loadSample()
        val fr = catalog.frenchChannelsSorted()
        // TF1 n'apparaît qu'une fois (meilleure version : Full HD), puis l'ordre de la télécommande
        assertEquals(listOf(1, 2, 6, 9, 13), fr.take(5).map { catalog.tntOf(it) })
        assertEquals("TF1 FHD", fr.first().name)
        assertEquals(1, fr.count { catalog.variantKey(it) == "tnt:1" })
        // Chaînes anglaises hors de la liste française (le contenu adulte n'est plus masqué d'office)
        assertFalse(fr.any { it.id == 5 })
        assertEquals(listOf(2, 1, 8), catalog.variantsOf(fr.first()).map { it.id })
    }

    @Test fun favorisEnTete() {
        loadSample()
        store.toggleFavorite("live:4")
        assertEquals(4, catalog.channelsOf("all").first().id)
        assertEquals(listOf(4), catalog.channelsOf("fav").map { it.id })
    }

    @Test fun versionChoisieRetenue() {
        loadSample()
        store.setLiveVariant("tnt:1", 8)
        assertEquals(8, catalog.frenchChannelsSorted().first().id)
    }

    @Test fun rechercheChaines() {
        loadSample()
        val tf1 = catalog.search("tf1").first
        assertEquals(1, tf1.size) // une seule ligne pour les 3 versions
        assertEquals("tnt:1", catalog.variantKey(tf1[0]))
        assertEquals(listOf(4), catalog.search("bfm").first.map { it.id })
        assertEquals(listOf(5), catalog.search("sky sports").first.map { it.id })
        assertTrue(catalog.search("xxxxx").first.isEmpty())
    }

    @Test fun rechercheFilms() {
        loadSample()
        // Sans tiret ni accent, une seule version (la française d'abord même si l'anglaise est plus récente)
        val spider = catalog.search("spiderman").second
        assertEquals(listOf(101), spider.map { it.id })
        assertEquals(listOf(103), catalog.search("diner de cons").second.map { it.id })
        assertEquals(listOf(103), catalog.search("CONS dîner").second.map { it.id })
        // Faute de frappe
        assertEquals(listOf(104), catalog.search("intersteller").second.map { it.id })
        assertEquals(listOf(201), catalog.search("lupin").third.map { it.id })
    }

    @Test fun rechercheIgnoreCategoriesMasquees() {
        loadSample()
        store.hiddenCategories = store.hiddenCategories + "movie:11"
        assertTrue(catalog.search("diner").second.isEmpty())
        // Copie de NORDINE : catégorie adulte retirée de l'appli, introuvable même en recherche
        assertTrue(catalog.search("chaine x").first.isEmpty())
    }

    @Test fun rechercheTropCourteOuBizarre() {
        loadSample()
        for (q in listOf("", " ", "a", "!!", "é", "*", "\\", "(", "%s", "\u0000")) {
            val (c, m, s) = catalog.search(q)
            assertTrue("« $q »", c.isEmpty() && m.isEmpty() && s.isEmpty())
        }
        catalog.search("a".repeat(500)) // très long : pas de plantage
    }

    @Test fun triDesFilms() {
        loadSample()
        val items = catalog.movies
        assertEquals(listOf(102, 103, 101, 104), catalog.sortItems(items, "recent").map { it.id })
        assertEquals(listOf(103, 104, 102, 101), catalog.sortItems(items, "rating").map { it.id })
        assertEquals(listOf(104, 103), catalog.sortItems(items, "az").take(2).map { it.id }) // interstellar, le dîner…
    }
}
