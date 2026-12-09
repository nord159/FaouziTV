package com.faouzi.tv

import com.faouzi.tv.data.Tags
import com.faouzi.tv.util.ChannelSort
import com.faouzi.tv.util.LangGuess
import com.faouzi.tv.util.CatalogGuard
import com.faouzi.tv.util.PlayErrorKind
import com.faouzi.tv.util.Privacy
import com.faouzi.tv.util.ProviderErrors
import com.faouzi.tv.util.SearchMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyTest {
    private val server = "http://exemple-iptv.net:8080"
    private val user = "jean123"
    private val pass = "S3cr3t!"

    @Test fun retireIdentifiantsEtServeur() {
        val txt = "IOException: $server/movie/$user/$pass/1234.mkv failed\n" +
            "at $server/player_api.php?username=$user&password=$pass&action=get_vod_streams"
        val out = Privacy.scrub(txt, server, user, pass)
        assertFalse(out.contains(user))
        assertFalse(out.contains(pass))
        assertFalse(out.contains("exemple-iptv"))
        assertTrue(out.contains("1234.mkv"))
    }

    @Test fun nettoieMemeSansConnaitreLeCompte() {
        val out = Privacy.scrub("http://autre.tv:80/live/bob/pwd99/55.ts", null, null, null)
        assertFalse(out.contains("bob")); assertFalse(out.contains("pwd99")); assertFalse(out.contains("autre.tv"))
    }

    @Test fun gardeLeLienGithub() {
        val out = Privacy.scrub("https://github.com/faouzibabylone/faouzitv", null, null, null)
        assertTrue(out.contains("github.com"))
    }
}

class ProviderErrorsTest {
    @Test fun messagesClairs() {
        assertTrue(ProviderErrors.message(PlayErrorKind.HTTP, 401).contains("expiré"))
        assertTrue(ProviderErrors.message(PlayErrorKind.HTTP, 458).contains("connexions"))
        assertTrue(ProviderErrors.message(PlayErrorKind.HTTP, 404).contains("n'existe plus"))
        assertTrue(ProviderErrors.message(PlayErrorKind.NETWORK, null).contains("Internet"))
    }

    @Test fun erreursDefinitives() {
        assertTrue(ProviderErrors.isPermanent(PlayErrorKind.HTTP, 404))
        assertTrue(ProviderErrors.isPermanent(PlayErrorKind.FORMAT, null))
        assertFalse(ProviderErrors.isPermanent(PlayErrorKind.HTTP, 403))
        assertFalse(ProviderErrors.isPermanent(PlayErrorKind.NETWORK, null))
    }

    @Test fun delaisCroissants() {
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L), (1..4).map { ProviderErrors.retryDelayMs(it) })
    }
}

class CatalogGuardTest {
    @Test fun refuseListeVideOuIllisible() {
        assertNotNull(CatalogGuard.reject("films", 0, 5000))
        assertNotNull(CatalogGuard.reject("films", -1, 0))
        assertNotNull(CatalogGuard.reject("films", 300, 5000))
    }

    @Test fun accepteListeNormale() {
        assertNull(CatalogGuard.reject("films", 4800, 5000))
        assertNull(CatalogGuard.reject("films", 6000, 5000))
        assertNull(CatalogGuard.reject("séries", 0, 0)) // premier lancement, fournisseur sans séries
        assertNull(CatalogGuard.reject("catégories", 10, 40)) // petites listes : pas de seuil
    }
}

class SearchMatchTest {
    private fun hit(name: String, query: String): Boolean {
        val n = SearchMatch.compact(SearchMatch.simplify(name))
        return SearchMatch.matches(n, SearchMatch.words(SearchMatch.simplify(query)))
    }
    private fun fuzzy(name: String, query: String): Boolean {
        val n = SearchMatch.compact(SearchMatch.simplify(name))
        return SearchMatch.fuzzyMatches(n, SearchMatch.words(SearchMatch.simplify(query)))
    }

    @Test fun ponctuationEtAccents() {
        assertTrue(hit("Spider-Man : No Way Home", "spiderman"))
        assertTrue(hit("Spider-Man : No Way Home", "spider man"))
        assertTrue(hit("Amélie Poulain", "amelie"))
        assertTrue(hit("L'Été meurtrier", "ete meurtrier"))
    }

    @Test fun motsDansLeDesordre() {
        assertTrue(hit("The Dark Knight", "knight dark"))
        assertFalse(hit("The Dark Knight", "batman"))
    }

    @Test fun fautesDeFrappe() {
        assertTrue(fuzzy("Spider-Man", "spdierman"))   // lettres inversées
        assertTrue(fuzzy("Interstellar", "intersteller")) // lettre changée
        assertTrue(fuzzy("Gladiator", "gladator"))     // lettre oubliée
        assertFalse(fuzzy("Gladiator", "titanic"))
        assertFalse(fuzzy("TF1", "tf2"))               // mots courts : pas de tolérance
    }

    @Test fun meilleursResultatsDAbord() {
        val q = SearchMatch.simplify("dune")
        assertTrue(SearchMatch.rank(SearchMatch.simplify("Dune"), q) > SearchMatch.rank(SearchMatch.simplify("Dune : Deuxième partie"), q))
        assertTrue(SearchMatch.rank(SearchMatch.simplify("Dune : Deuxième partie"), q) > SearchMatch.rank(SearchMatch.simplify("Les Dunes"), q))
    }
}

class TagsTest {
    @Test fun langueDesCategories() {
        assertEquals("FR", Tags.langOf("FR | ACTION"))
        assertEquals("FR", Tags.langOf("|FR| Films 2024"))
        assertEquals("VOSTFR", Tags.langOf("Séries VOSTFR"))
        assertEquals("EN", Tags.langOf("EN - Comedy"))
        assertEquals("AR", Tags.langOf("AR | أفلام"))
    }

    @Test fun titrePropre() {
        assertEquals("Dune", Tags.cleanTitle("FR - Dune (2021)"))
        assertEquals("Inception", Tags.cleanTitle("Inception 4K"))
        assertEquals("Earth Abides", Tags.cleanTitle("Earth Abides (2024) (US)"))
        assertEquals("Ludwig", Tags.cleanTitle("FR - Ludwig (2024) (GB)"))
    }

    @Test fun normalisation() {
        assertEquals("amelie", Tags.normalize("Amélie"))
    }
}

class UpdaterTest {
    @Test fun numeroDeVersion() {
        assertEquals(12, com.faouzi.tv.update.Updater.versionCodeOf("v1.0.12"))
        assertEquals(4, com.faouzi.tv.update.Updater.versionCodeOf("v1.0.4"))
        assertNull(com.faouzi.tv.update.Updater.versionCodeOf("latest"))
    }
}

class FrameRateTest {
    private val m60 = com.faouzi.tv.util.FrameRate.Mode(1, 3840, 2160, 60f)
    private val m24 = com.faouzi.tv.util.FrameRate.Mode(2, 3840, 2160, 23.976f)
    private val m50 = com.faouzi.tv.util.FrameRate.Mode(3, 3840, 2160, 50f)
    private val hd24 = com.faouzi.tv.util.FrameRate.Mode(4, 1920, 1080, 24f)
    private val modes = listOf(m60, m24, m50, hd24)

    @Test fun filmEn24p() {
        assertEquals(2, com.faouzi.tv.util.FrameRate.pick(modes, m60, 23.976f))
    }

    @Test fun video25ipsVers50Hz() {
        assertEquals(3, com.faouzi.tv.util.FrameRate.pick(modes, m60, 25f))
    }

    @Test fun rienAChanger() {
        assertNull(com.faouzi.tv.util.FrameRate.pick(modes, m60, 30f))  // 60 Hz déjà bon
        assertNull(com.faouzi.tv.util.FrameRate.pick(modes, m60, -1f))  // fréquence inconnue
    }
}

class AdultTest {
    @Test fun categoriesAdultes() {
        assertTrue(Tags.isAdult("XXX | Adult"))
        assertTrue(Tags.isAdult("FR | ADULTES +18"))
        assertFalse(Tags.isAdult("FR | Films d'action"))
        assertFalse(Tags.isAdult("Séries 2018"))
        assertFalse(Tags.isAdult("FR | SÉRIES ANIMATION ADULTE"))
        assertFalse(Tags.isAdult("EN | Adult Swim"))
        assertFalse(Tags.isAdult("Dessins animés pour adultes"))
        assertTrue(Tags.isAdult("Animation XXX"))
    }

    @Test fun versionsDuMemeTitre() {
        assertEquals("South Park", Tags.cleanTitle("EN - South Park"))
        assertEquals("South Park", Tags.cleanTitle("SC - South Park (1997) (US)"))
        assertEquals("South Park", Tags.cleanTitle("AR-ANM-S - South Park"))
        assertEquals("EN", Tags.langOfName("EN - South Park"))
        assertEquals("AR", Tags.langOfName("AR-ANM-S - South Park"))
        assertEquals("", Tags.langOfName("South Park"))
        assertEquals("EN", Tags.langOf("ENGLISH SERIES"))
    }
}

class ChannelSortTest {
    @Test fun uneSeuleTf1() {
        // Copie de NORDINE : toutes les TF1 du fournisseur regroupées sous une seule ligne
        for (n in listOf("TF1", "|FR| TF1 FHD", "FR: TF1 ᴴᴰ", "TF1 FHD ²", "FR - TF1 (backup) 3", "TF1 HEVC", "FR| TF1 4K"))
            assertEquals(n, "tnt:1", ChannelSort.groupKey(n))
        assertEquals("tnt:2", ChannelSort.groupKey("France 2"))
        assertEquals("tnt:2", ChannelSort.groupKey("FR: France 2 FHD 2"))
        assertEquals("tnt:3", ChannelSort.groupKey("France 3"))
        assertEquals("tnt:6", ChannelSort.groupKey("M6 HD"))
    }

    @Test fun numerosTnt() {
        assertEquals(1, ChannelSort.tntNumber("|FR| TF1 FHD"))
        assertEquals(2, ChannelSort.tntNumber("FR: France 2 HD"))
        assertEquals(21, ChannelSort.tntNumber("FR - L'Équipe"))
        assertEquals(20, ChannelSort.tntNumber("TF1 Séries Films HD"))
        assertEquals(13, ChannelSort.tntNumber("BFM TV (backup)"))
        assertEquals(null, ChannelSort.tntNumber("FR: TF1 +1"))
        assertEquals(null, ChannelSort.tntNumber("FR: France 3 Bretagne"))
    }

    @Test fun themes() {
        assertEquals(ChannelSort.Theme.SPORT, ChannelSort.theme("FR: beIN Sports 1 HD"))
        assertEquals(ChannelSort.Theme.SPORT, ChannelSort.theme("Canal+ Sport"))
        assertEquals(ChannelSort.Theme.CINEMA, ChannelSort.theme("Canal+ Cinéma"))
        assertEquals(ChannelSort.Theme.INFO, ChannelSort.theme("FR| franceinfo"))
        assertEquals(ChannelSort.Theme.DOCS, ChannelSort.theme("National Geographic"))
        assertEquals(ChannelSort.Theme.MUSIC, ChannelSort.theme("MTV Hits"))
        assertEquals(ChannelSort.Theme.SPORT, ChannelSort.theme("Chaîne 42", "FR| SPORTS"))
        assertEquals(ChannelSort.Theme.OTHER, ChannelSort.theme("M6 HD", "FR| GENERALISTES"))
    }
}

class ChannelVariantTest {
    @Test fun memeChaine() {
        assertEquals(ChannelSort.baseName("FR: TF1"), ChannelSort.baseName("|FR| TF1 FHD"))
        assertEquals(ChannelSort.baseName("TF1 HD"), ChannelSort.baseName("TF1 4K"))
        assertEquals(ChannelSort.baseName("TF1"), ChannelSort.baseName("TF1 (backup)"))
    }

    @Test fun qualites() {
        assertEquals("Full HD", ChannelSort.qualityLabel("TF1 FHD"))
        assertEquals("HD", ChannelSort.qualityLabel("TF1 HD"))
        assertEquals("HD", ChannelSort.qualityLabel("TF1 ᴴᴰ"))
        assertEquals("4K", ChannelSort.qualityLabel("TF1 UHD"))
        assertEquals("Secours", ChannelSort.qualityLabel("TF1 HD backup"))
        assertEquals("Standard", ChannelSort.qualityLabel("TF1"))
        assertTrue(ChannelSort.qualityRank("TF1 FHD") > ChannelSort.qualityRank("TF1 4K"))
        assertTrue(ChannelSort.qualityRank("TF1") > ChannelSort.qualityRank("TF1 backup"))
    }
}

class LangGuessTest {
    @Test fun titres() {
        assertFalse(LangGuess.foreign("La Casa de Papel", ""))
        assertFalse(LangGuess.foreign("Le Bureau des Légendes", ""))
        assertFalse(LangGuess.foreign("Pokémon : Détective Pikachu", ""))
        assertTrue(LangGuess.foreign("Diriliş: Ertuğrul", ""))
        assertTrue(LangGuess.foreign("El Niño", ""))
    }

    @Test fun resumes() {
        assertFalse(LangGuess.foreignText("Un ancien agent secret doit reprendre du service pour sauver sa fille enlevée par un gang."))
        assertFalse(LangGuess.foreignText("A former secret agent must return to duty to save his daughter, who was kidnapped by a gang."))
        assertTrue(LangGuess.foreignText("Un ex agente secreto debe volver al servicio para salvar a su hija, secuestrada por una banda del cartel."))
        assertTrue(LangGuess.foreignText("Ein ehemaliger Geheimagent muss wieder in den Dienst, um seine Tochter zu retten, die von einer Bande entführt wurde."))
        assertTrue(LangGuess.foreignText("Un ex agente segreto deve tornare in servizio per salvare sua figlia, rapita da una banda della mafia."))
    }
}

class AsianTest {
    @Test fun categories() {
        assertTrue(com.faouzi.tv.data.Tags.isAsian("FR| MANGAS VOSTFR"))
        assertTrue(com.faouzi.tv.data.Tags.isAsian("Animes"))
        assertTrue(com.faouzi.tv.data.Tags.isAsian("|FR| FILMS ASIATIQUES"))
        assertTrue(com.faouzi.tv.data.Tags.isAsian("K-DRAMA"))
        assertTrue(com.faouzi.tv.data.Tags.isAsian("Séries Coréennes"))
        assertTrue(com.faouzi.tv.data.Tags.isAsian("JAPON"))
        assertFalse(com.faouzi.tv.data.Tags.isAsian("FR| ANIMATION"))
        assertFalse(com.faouzi.tv.data.Tags.isAsian("Drame"))
        assertFalse(com.faouzi.tv.data.Tags.isAsian("FR| ACTION"))
        assertFalse(com.faouzi.tv.data.Tags.isAsian("Dessins animés"))
        assertFalse(com.faouzi.tv.data.Tags.isAsian("Chinatown"))
    }
}

class TopChartsTest {
    @Test fun lecture() {
        val json = """{"updated": 1, "movies": [""" + (1..6).joinToString(",") { """{"t":"Film $it","o":"Movie $it","y":2026}""" } +
            """], "series": [""" + (1..6).joinToString(",") { """{"t":"Série $it","o":"","y":0}""" } + "]}"
        val c = com.faouzi.tv.data.TopCharts.parse(json)
        assertNotNull(c)
        assertEquals(6, c!!.movies.size)
        assertEquals("Movie 1", c.movies[0].original)
        assertEquals(2026, c.movies[0].year)
        assertNull(com.faouzi.tv.data.TopCharts.parse("pas du json"))
    }
}

class ImgTest {
    @Test fun tmdb() {
        assertEquals("https://image.tmdb.org/t/p/w342/abc.jpg", com.faouzi.tv.util.Img.poster("https://image.tmdb.org/t/p/original/abc.jpg"))
        assertEquals("https://image.tmdb.org/t/p/w1280/abc.jpg", com.faouzi.tv.util.Img.backdrop("https://image.tmdb.org/t/p/w600_and_h900_bestv2/abc.jpg"))
        assertEquals("http://panel.example/img/abc.jpg", com.faouzi.tv.util.Img.poster("http://panel.example/img/abc.jpg"))
        assertEquals(null, com.faouzi.tv.util.Img.poster(null))
    }
}

class IdIndexTest {
    @Test fun recherche() {
        val idx = com.faouzi.tv.util.IdIndex.of(listOf(5 to "a", 1 to "b", 9 to "c", 5 to "d")) { it.first }
        assertEquals("b", idx[1]?.second)
        assertEquals("a", idx[5]?.second) // premier gardé en cas de doublon
        assertEquals("c", idx[9]?.second)
        assertEquals(null, idx[2])
        assertEquals(3, idx.size)
        assertEquals(null, com.faouzi.tv.util.IdIndex.empty<String>()[1])
    }

    @Test fun resumeRusseOuArabeEtranger() {
        assertTrue(LangGuess.nonLatinShare("Молодой человек возвращается в родной город.") > 0.3)
        assertTrue(LangGuess.nonLatinShare("يعود شاب إلى مدينته ليكتشف الحقيقة عن عائلته") > 0.3)
        assertTrue(LangGuess.nonLatinShare("Δράμα / Επ. Φαντασία") > 0.3)
        assertTrue(LangGuess.nonLatinShare("Un jeune homme revient dans sa ville natale.") < 0.3)
    }
}

class CreditsTest {
    @Test fun nomsDeLaDistribution() {
        val n = com.faouzi.tv.util.Credits.names("Omar Sy, Laurent Lafitte ; Ludivine Sagnier, omar sy, N/A, ")
        assertEquals(listOf("Omar Sy", "Laurent Lafitte", "Ludivine Sagnier"), n)
        assertTrue(com.faouzi.tv.util.Credits.names(null).isEmpty())
    }

    @Test fun rolesRetrouvesDansLeCatalogue() {
        data class It(val t: String, val y: Int)
        val credits = listOf(Triple("Intouchables", "Intouchables", 2011), Triple("Lupin", "Lupin", 2021), Triple("Absent", "", 2000))
        val items = sequenceOf(It("Lupin", 2021), It("Intouchables", 2011), It("Intouchables", 1990), It("Autre", 2011))
        val found = com.faouzi.tv.util.Credits.match(credits, items, { it.t }, { it.y })
        assertEquals(listOf(It("Intouchables", 2011), It("Lupin", 2021)), found)
    }

    @Test fun quebecDetected() {
        assertTrue(Tags.isQuebec("FR - Matrix (VFQ)"))
        assertTrue(Tags.isQuebec("QUEBEC FILMS"))
        assertTrue(Tags.isQuebec("Films Québécois"))
        assertFalse(Tags.isQuebec("FR - Matrix (1999)"))
        assertFalse(Tags.isQuebec("FRANCE FILMS"))
    }
}

class SportTitleTest {
    @Test fun evenements() {
        org.junit.Assert.assertTrue(com.faouzi.tv.util.SportTitle.isEvent("Football : Marseille - Lille"))
        org.junit.Assert.assertTrue(com.faouzi.tv.util.SportTitle.isEvent("Ligue des champions : PSG / Bayern"))
        org.junit.Assert.assertTrue(com.faouzi.tv.util.SportTitle.isEvent("Formule 1 - Grand Prix d'Abu Dhabi"))
        org.junit.Assert.assertFalse(com.faouzi.tv.util.SportTitle.isEvent("L'Équipe du soir"))
        org.junit.Assert.assertFalse(com.faouzi.tv.util.SportTitle.isEvent("Ligue 1 magazine"))
        org.junit.Assert.assertFalse(com.faouzi.tv.util.SportTitle.isEvent("Les Feux de l'amour"))
    }
}
