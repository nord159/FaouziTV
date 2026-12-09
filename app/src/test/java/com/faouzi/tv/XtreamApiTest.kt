package com.faouzi.tv

import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.Credentials
import com.faouzi.tv.data.XtreamApi
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/**
 * Lecture des réponses Xtream : le fournisseur peut renvoyer des champs manquants, null, du mauvais type,
 * une page d'erreur HTML ou un fichier coupé. Rien de tout ça ne doit faire planter l'app.
 * (Robolectric : android.util.JsonReader et Base64 sont ceux d'Android.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class XtreamParseTest {
    @get:Rule val tmp = TemporaryFolder()
    private val api = XtreamApi(Credentials("http://exemple.invalid:8080", "u", "p"))

    private fun file(json: String): File = tmp.newFile().apply { writeText(json) }

    @Test fun chainesNormales() {
        val list = api.parseLive(file("""[
            {"num":1,"name":"TF1","stream_id":11,"stream_icon":"http://x/tf1.png","category_id":"3","epg_channel_id":"tf1.fr"},
            {"num":"2","name":"FRANCE 2","stream_id":"12","stream_icon":"","category_id":3,"epg_channel_id":null}
        ]"""))
        assertEquals(2, list.size)
        assertEquals(11, list[0].id); assertEquals(1, list[0].num); assertEquals("http://x/tf1.png", list[0].icon)
        assertEquals("tf1.fr", list[0].epgId)
        // Nombres en texte, catégorie en nombre, icône vide, EPG null
        assertEquals(12, list[1].id); assertEquals(2, list[1].num); assertEquals("3", list[1].categoryId)
        assertNull(list[1].icon); assertNull(list[1].epgId)
    }

    @Test fun chaineSansIdentifiantIgnoree() {
        val list = api.parseLive(file("""[
            {"name":"Sans id"}, {"stream_id":null,"name":"Id null"}, {"stream_id":"abc","name":"Id texte"},
            {"stream_id":5}
        ]"""))
        assertEquals(1, list.size)
        val ch = list[0]
        assertEquals(5, ch.id); assertEquals("", ch.name); assertEquals(0, ch.num); assertEquals("", ch.categoryId)
    }

    @Test fun champsInattendus() {
        // Tableaux, objets imbriqués, booléens, nombres décimaux : on garde ce qui est utile, on saute le reste
        val list = api.parseLive(file("""[
            {"stream_id":7.0,"num":3,"name":["TMC","autre"],"category_id":"1","tv_archive":true,"extra":{"a":[1,2,{"b":null}]}},
            {"stream_id":8,"name":"W9","stream_icon":["http://x/w9.png"],"category_id":"1"}
        ]"""))
        // "7.0" n'est pas un entier valide : chaîne ignorée sans plantage
        assertEquals(listOf(8), list.map { it.id })
        assertEquals("http://x/w9.png", list[0].icon)
    }

    @Test fun formatObjetAuLieuDeTableau() {
        val list = api.parseLive(file("""{"1":{"stream_id":1,"name":"A"},"2":{"stream_id":2,"name":"B"},"x":"pas un objet"}"""))
        assertEquals(listOf(1, 2), list.map { it.id })
    }

    @Test fun reponsesCasseesNePlantentPas() {
        for (bad in listOf("", "null", "[]", "{}", "\"texte\"", "42", "<html><body>502 Bad Gateway</body></html>", "[1,2,\"a\",null]")) {
            assertTrue("« $bad »", api.parseLive(file(bad)).isEmpty())
            assertTrue("« $bad »", api.parseMovies(file(bad)).isEmpty())
            assertTrue("« $bad »", api.parseSeries(file(bad)).isEmpty())
            assertTrue("« $bad »", api.parseCategories(file(bad), ContentType.LIVE).isEmpty())
        }
        assertTrue(api.parseLive(File(tmp.root, "absent.json")).isEmpty())
    }

    @Test fun fichierCoupeGardeLeDebut() {
        val list = api.parseLive(file("""[{"stream_id":1,"name":"A"},{"stream_id":2,"name":"B"},{"stream_id":3,"na"""))
        assertEquals(listOf(1, 2), list.map { it.id })
    }

    @Test fun comptageRepereLesFichiersAbimes() {
        assertEquals(2, api.countItems(file("""[{"stream_id":1},{"stream_id":2},{"name":"sans id"},{"stream_id":""}]"""), "stream_id"))
        // Coupé en plein milieu : -1, la liste enregistrée ne doit pas être remplacée
        assertEquals(-1, api.countItems(file("""[{"stream_id":1},{"stream_id":2"""), "stream_id"))
        // Page d'erreur : 0 élément (refusé par CatalogGuard s'il y avait déjà une liste) ; réponse vide : illisible
        assertEquals(0, api.countItems(file("<html>Erreur</html>"), "stream_id"))
        assertEquals(-1, api.countItems(file(""), "stream_id"))
        assertEquals(-1, api.countItems(File(tmp.root, "absent.json"), "stream_id"))
    }

    @Test fun categories() {
        val cats = api.parseCategories(file("""[
            {"category_id":"1","category_name":"FR| CINEMA","parent_id":0},
            {"category_id":2,"category_name":null},
            {"category_name":"sans id"}
        ]"""), ContentType.MOVIE)
        assertEquals(listOf("1", "2"), cats.map { it.id })
        assertEquals("FR", cats[0].lang)
        assertEquals("", cats[1].name)
        assertEquals("movie:1", cats[0].key)
    }

    @Test fun films() {
        val list = api.parseMovies(file("""[
            {"stream_id":1,"name":"Film A (2021)","added":"1700000000","rating":"7.5","container_extension":"mkv","releasedate":"2021-05-01","category_id":"9"},
            {"stream_id":2,"name":"Film B","added":"","rating":"","rating_5based":4.5,"stream_icon":"ftp://x"},
            {"stream_id":3,"name":"Film C","rating":"55","added":"hier","container_extension":null}
        ]"""))
        assertEquals(3, list.size)
        with(list[0]) { assertEquals(7.5, rating, 0.0); assertEquals(1700000000L, added); assertEquals("mkv", ext); assertEquals("2021", year) }
        with(list[1]) { assertEquals(9.0, rating, 0.0); assertEquals(0L, added); assertNull(image); assertEquals("mp4", ext) }
        with(list[2]) { assertEquals(10.0, rating, 0.0); assertEquals(0L, added); assertEquals("mp4", ext) }
    }

    @Test fun adresseDuServeur() {
        assertEquals(Credentials("http://iptv.exemple:8080", "u", "p"), XtreamApi.parseInput(" iptv.exemple:8080/ ", " u ", "p"))
        // Espace tapé par erreur après « http:// »
        assertEquals(Credentials("http://pl.exemple.com:80", "123", "456"), XtreamApi.parseInput("http:// pl.exemple.com:80", "123 ", " 456"))
        assertEquals("https://x.tv", XtreamApi.parseInput("https://x.tv/player_api.php", "u", "p").server)
        // Lien complet get.php : identifiants repris du lien (mot de passe avec caractères spéciaux)
        val c = XtreamApi.parseInput("http://x.tv:80/get.php?username=jean&password=a%26b%3Dc&type=m3u_plus", "", "")
        assertEquals(Credentials("http://x.tv:80", "jean", "a&b=c"), c)
        // Ce qui est tapé à la main l'emporte sur le lien
        assertEquals("moi", XtreamApi.parseInput("http://x.tv/get.php?username=jean&password=p", "moi", "").user)
        assertEquals("http://x.tv", XtreamApi.parseInput("http://x.tv/c/", "u", "p").server)
    }

    @Test fun series() {
        val list = api.parseSeries(file("""[
            {"series_id":5,"name":"Série","cover":"http://x/c.jpg","backdrop_path":["http://x/b.jpg"],"last_modified":"1700000000","releaseDate":"2019-01-01"},
            {"series_id":"6","name":"Sans rien","backdrop_path":[]}
        ]"""))
        assertEquals(listOf(5, 6), list.map { it.id })
        assertEquals("http://x/b.jpg", list[0].backdrop); assertEquals("2019", list[0].year)
        assertNull(list[1].image); assertNull(list[1].backdrop); assertEquals(ContentType.SERIES, list[1].type)
    }
}

/** Réponses du serveur pour la connexion, les fiches et le guide TV (serveur HTTP local de test). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class XtreamServerTest {
    private lateinit var server: MockWebServer
    private lateinit var api: XtreamApi

    @Before fun start() {
        server = MockWebServer(); server.start()
        api = XtreamApi(Credentials(server.url("/").toString().trimEnd('/'), "u", "p"))
    }

    @After fun stop() { server.shutdown() }

    private fun reply(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    @Test fun connexion() {
        reply("""{"user_info":{"auth":1,"status":"Active"}}"""); assertNull(api.checkLogin())
        reply("""{"user_info":{"auth":"1"}}"""); assertNull(api.checkLogin())
        reply("""{"user_info":{"auth":true,"status":"active"}}"""); assertNull(api.checkLogin())
        reply("""{"user_info":{"auth":0}}"""); assertEquals("Identifiant ou mot de passe incorrect", api.checkLogin())
        reply("""{"user_info":{"auth":1,"status":"Expired"}}"""); assertEquals("Compte Expired", api.checkLogin())
        reply("""[]"""); assertNotNull(api.checkLogin())
        reply("""{}"""); assertEquals("Réponse inattendue du serveur", api.checkLogin())
        reply("<html>Forbidden</html>"); assertNotNull(api.checkLogin())
        reply("", 503); assertTrue(api.checkLogin()!!.startsWith("Serveur injoignable"))
    }

    @Test fun expiration() {
        reply("""{"user_info":{"exp_date":"1800000000"}}"""); assertEquals(1800000000L, api.expiry())
        reply("""{"user_info":{"exp_date":null}}"""); assertNull(api.expiry())
        reply("""{"user_info":{}}"""); assertNull(api.expiry())
        reply("pas du json"); assertNull(api.expiry())
    }

    @Test fun ficheFilm() {
        reply("""{"info":{"plot":"","description":"Résumé","genre":"Action","releasedate":"2020-02-02","rating":"6.4",
            "backdrop_path":["","http://x/b.jpg"],"cast":"","actors":"A, B","youtube_trailer":null,"trailer":"abc"}}""")
        val m = api.vodInfo(1)!!
        assertEquals("Résumé", m.plot); assertEquals("2020", m.year); assertEquals(6.4, m.rating, 0.0)
        assertEquals("http://x/b.jpg", m.backdrop); assertEquals("A, B", m.cast); assertEquals("abc", m.trailer)
        // Certains serveurs renvoient "info": [] pour un film sans fiche
        reply("""{"info":[],"movie_data":{}}"""); assertNull(api.vodInfo(2))
        reply("""{}"""); assertNull(api.vodInfo(3))
        reply("""{"info":{"rating":"N/A","backdrop_path":null,"cover_big":"http://x/c.jpg"}}""")
        with(api.vodInfo(4)!!) { assertEquals(0.0, rating, 0.0); assertEquals("http://x/c.jpg", backdrop); assertEquals("", plot) }
    }

    @Test fun ficheFilmErreurServeur() {
        reply("", 500)
        try { api.vodInfo(1); throw AssertionError("IOException attendue") } catch (_: IOException) { }
    }

    @Test fun episodesParSaison() {
        reply("""{"info":{"plot":"P","releaseDate":"2018-01-01"},"episodes":{
            "2":[{"id":"21","episode_num":1,"title":"S2E1","container_extension":"mkv","info":{"duration_secs":"1500"}}],
            "1":[{"id":"12","episode_num":"2","title":"S1E2"},{"id":"11","episode_num":1,"title":"S1E1","info":[]}]
        }}""")
        val s = api.seriesInfo(9)
        assertEquals(listOf("11", "12", "21"), s.episodes.map { it.id })
        assertEquals(listOf(1, 2), s.seasons)
        assertEquals("mp4", s.episodes[0].ext); assertEquals("mkv", s.episodes[2].ext); assertEquals(1500, s.episodes[2].durationSecs)
        assertEquals("S1E2", s.episodes[1].title)
        assertEquals("12", s.next(s.episodes[0])?.id)
        assertNull(s.next(s.episodes[2]))
    }

    @Test fun episodesEnTableau() {
        reply("""{"info":[],"episodes":[[{"id":"1","episode_num":1}],[{"id":"2","episode_num":1,"season":"2"}]]}""")
        val s = api.seriesInfo(1)
        assertEquals(listOf(1, 2), s.episodes.map { it.season })
        assertEquals("", s.plot)
    }

    @Test fun titreEpisodeNettoye() {
        reply("""{"info":{},"episodes":{"1":[{"id":"1","episode_num":1,"title":"FR - Earth Abides (2024) (US) - S01E01 - Alone"}]}}""")
        assertEquals("Alone", api.seriesInfo(1).episodes[0].title)
    }

    @Test fun serieSansEpisodes() {
        for (body in listOf("""{"info":{}}""", """{"episodes":[]}""", """{"episodes":null}""", """{"episodes":{"1":null}}""", """{"episodes":"?"}""")) {
            reply(body)
            assertTrue(body, api.seriesInfo(1).episodes.isEmpty())
        }
    }

    @Test fun guideTv() {
        val t = android.util.Base64.encodeToString("Journal de 20h".toByteArray(), android.util.Base64.NO_WRAP)
        reply("""{"epg_listings":[
            {"title":"$t","description":"","start_timestamp":"2000","stop_timestamp":"3000"},
            {"title":"Pas du base64 !","description":null,"start_timestamp":"1000","stop_timestamp":"2000"},
            {"title":"sans heure"}
        ]}""")
        val epg = api.shortEpg(1)
        assertEquals(2, epg.size)
        assertEquals(1_000_000L, epg[0].start) // trié par heure, en millisecondes (titre illisible gardé tel quel, sans plantage)
        assertEquals("Journal de 20h", epg[1].title)
        reply("""{"epg_listings":[]}"""); assertTrue(api.shortEpg(1).isEmpty())
        reply("""{}"""); assertTrue(api.shortEpg(1).isEmpty())
    }
}
