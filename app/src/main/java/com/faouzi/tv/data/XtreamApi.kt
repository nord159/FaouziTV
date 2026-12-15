package com.faouzi.tv.data

import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class XtreamApi(val creds: Credentials) {

    companion object {
        const val USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20"

        val http: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
            }
            .build()

        /** Accepte "monserveur.com:8080", "http://x:80/", ou un lien get.php complet. */
        fun parseInput(serverRaw: String, userRaw: String, passRaw: String): Credentials {
            // Espaces tapés par erreur à la télécommande (« http:// monserveur.com ») : on les enlève tous
            val ws = Regex("\\s+")
            var server = serverRaw.replace(ws, "")
            var user = userRaw.replace(ws, "")
            var pass = passRaw.replace(ws, "")
            if (server.contains("username=")) {
                val q = server.substringAfter('?')
                q.split('&').forEach {
                    val k = it.substringBefore('=')
                    val v = java.net.URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
                    if (k == "username" && user.isEmpty()) user = v
                    if (k == "password" && pass.isEmpty()) pass = v
                }
                server = server.substringBefore('?')
            }
            if (!server.startsWith("http://", true) && !server.startsWith("https://", true)) server = "http://$server"
            server = server.trimEnd('/')
            for (suffix in listOf("/player_api.php", "/get.php", "/xmltv.php", "/c")) {
                if (server.endsWith(suffix, true)) server = server.dropLast(suffix.length)
            }
            return Credentials(server.trimEnd('/'), user, pass)
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private val base get() = "${creds.server}/player_api.php?username=${enc(creds.user)}&password=${enc(creds.pass)}"

    fun liveUrl(id: Int, ext: String) = CatalogLiveEndpoint.url(creds.server, creds.user, creds.pass, id, ext)

    @Volatile private var providerLiveFormats: Set<String> = emptySet()
    fun liveFormats(preferred: List<String>): List<String> =
        CatalogLiveEndpoint.supportedFormats(preferred, providerLiveFormats)

    private fun rememberLiveFormats(user: JSONObject) {
        val formats = user.optJSONArray("allowed_output_formats") ?: return
        providerLiveFormats = CatalogLiveEndpoint.knownFormats((0 until formats.length()).map { formats.optString(it) })
    }
    fun movieUrl(id: Int, ext: String) = "${creds.server}/movie/${creds.user}/${creds.pass}/$id.${ext.ifBlank { "mp4" }}"
    fun episodeUrl(id: String, ext: String) = "${creds.server}/series/${creds.user}/${creds.pass}/$id.${ext.ifBlank { "mp4" }}"

    private fun get(url: String): String {
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Erreur serveur ${r.code}")
            return r.body?.string() ?: ""
        }
    }

    /** Télécharge une action vers un fichier (gros catalogues). */
    fun download(action: String, dest: File) {
        val tmp = File(dest.parentFile, dest.name + ".tmp")
        http.newCall(Request.Builder().url("$base&action=$action").build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Erreur serveur ${r.code}")
            r.body!!.byteStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
        }
        if (!tmp.renameTo(dest)) {
            dest.delete(); tmp.renameTo(dest)
        }
    }

    /** Vérifie les identifiants. Renvoie un message d'erreur ou null si OK. */
    fun checkLogin(): String? {
        val body = try { get(base) } catch (e: Exception) { return "Serveur injoignable : ${e.message}" }
        return try {
            val o = JSONObject(body)
            val ui = o.optJSONObject("user_info") ?: return "Réponse inattendue du serveur"
            val auth = ui.opt("auth")?.toString()
            if (auth != "1" && auth != "true") return "Identifiant ou mot de passe incorrect"
            val status = ui.optString("status")
            if (status.isNotEmpty() && !status.equals("Active", true)) return "Compte $status"
            rememberLiveFormats(ui)
            null
        } catch (e: Exception) {
            "Identifiant ou mot de passe incorrect"
        }
    }

    /** Date d'expiration du compte (secondes), ou null. */
    fun expiry(): Long? = try {
        JSONObject(get(base)).optJSONObject("user_info")?.let { user ->
            val auth = user.opt("auth")?.toString()
            if (auth == "1" || auth == "true") rememberLiveFormats(user)
            user.opt("exp_date")?.toString()?.toLongOrNull()
        }
    } catch (e: Exception) { null }

    fun vodInfo(id: Int): MovieInfo? {
        val o = JSONObject(get("$base&action=get_vod_info&vod_id=$id"))
        val info = o.optJSONObject("info") ?: return null
        return MovieInfo(
            id = id,
            plot = info.str("plot").ifBlank { info.str("description") },
            genre = info.str("genre"),
            year = info.str("releasedate").ifBlank { info.str("release_date") }.take(4),
            duration = info.str("duration"),
            rating = info.str("rating").toDoubleOrNull() ?: 0.0,
            backdrop = firstImage(info.opt("backdrop_path")) ?: info.str("cover_big").ifBlank { null },
            cast = info.str("cast").ifBlank { info.str("actors") },
            director = info.str("director"),
            trailer = info.str("youtube_trailer").ifBlank { info.str("trailer") },
            tmdbId = info.str("tmdb_id").ifBlank { info.str("tmdb") }.trim().toIntOrNull() ?: 0,
        )
    }

    fun seriesInfo(id: Int): SeriesInfo {
        val o = JSONObject(get("$base&action=get_series_info&series_id=$id"))
        val info = o.optJSONObject("info") ?: JSONObject()
        val eps = ArrayList<Episode>()
        fun addEp(e: JSONObject, seasonKey: Int) {
            val ei = e.optJSONObject("info") ?: JSONObject()
            eps += Episode(
                id = e.str("id"),
                season = e.str("season").toIntOrNull() ?: seasonKey,
                episodeNum = e.str("episode_num").toIntOrNull() ?: 0,
                title = episodeTitle(e.str("title")),
                ext = e.str("container_extension").ifBlank { "mp4" },
                plot = ei.str("plot"),
                image = ei.str("movie_image").ifBlank { null },
                durationSecs = ei.str("duration_secs").toIntOrNull() ?: 0,
            )
        }
        when (val episodes = o.opt("episodes")) {
            is JSONObject -> episodes.keys().forEach { k ->
                val arr = episodes.optJSONArray(k) ?: return@forEach
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { addEp(it, k.toIntOrNull() ?: 0) }
            }
            is JSONArray -> for (i in 0 until episodes.length()) {
                when (val x = episodes.opt(i)) {
                    is JSONArray -> for (j in 0 until x.length()) x.optJSONObject(j)?.let { addEp(it, i + 1) }
                    is JSONObject -> addEp(x, 0)
                }
            }
        }
        eps.sortWith(compareBy({ it.season }, { it.episodeNum }))
        return SeriesInfo(
            seriesId = id,
            plot = info.str("plot"),
            genre = info.str("genre"),
            year = info.str("releaseDate").ifBlank { info.str("release_date") }.take(4),
            rating = info.str("rating").toDoubleOrNull() ?: 0.0,
            backdrop = firstImage(info.opt("backdrop_path")),
            cover = info.str("cover").ifBlank { null },
            cast = info.str("cast"),
            episodes = eps,
            trailer = info.str("youtube_trailer"),
            tmdbId = info.str("tmdb").ifBlank { info.str("tmdb_id") }.trim().toIntOrNull() ?: 0,
        )
    }

    /** « FR - Earth Abides (2024) (US) - S01E01 - Alone » → « Alone » (inchangé s'il n'y a que le numéro). */
    private fun episodeTitle(raw: String): String {
        val m = Regex("(?i)\\bS\\d{1,2}\\s*E\\d{1,3}\\b\\s*[-:|]?\\s*").find(raw) ?: return raw.trim()
        return raw.substring(m.range.last + 1).trim(' ', '-', '|', ':').ifBlank { raw.trim() }
    }

    fun shortEpg(streamId: Int, limit: Int = 8): List<EpgEntry> {
        val o = JSONObject(get("$base&action=get_short_epg&stream_id=$streamId&limit=$limit"))
        val arr = o.optJSONArray("epg_listings") ?: return emptyList()
        val out = ArrayList<EpgEntry>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val start = e.str("start_timestamp").toLongOrNull() ?: continue
            val end = e.str("stop_timestamp").toLongOrNull() ?: continue
            out += EpgEntry(b64(e.str("title")), b64(e.str("description")), start * 1000, end * 1000)
        }
        return out.sortedBy { it.start }
    }

    /**
     * Replay : émissions déjà passées que le fournisseur a gardées (get_simple_data_table), de la plus récente à la plus ancienne.
     */
    fun archiveEpg(streamId: Int): List<EpgEntry> {
        val o = JSONObject(get("$base&action=get_simple_data_table&stream_id=$streamId"))
        val arr = o.optJSONArray("epg_listings") ?: return emptyList()
        val now = System.currentTimeMillis()
        val out = ArrayList<EpgEntry>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val start = e.str("start_timestamp").toLongOrNull() ?: continue
            val end = e.str("stop_timestamp").toLongOrNull() ?: continue
            if (end * 1000 > now) continue
            // has_archive absent : on suppose que c'est gardé (le fournisseur l'annonce sur la chaîne)
            if (e.has("has_archive") && e.str("has_archive").trim() != "1") continue
            out += EpgEntry(b64(e.str("title")), b64(e.str("description")), start * 1000, end * 1000, e.str("start"))
        }
        return out.sortedByDescending { it.start }.distinctBy { it.start }
    }

    fun replayUrl(streamId: Int, e: EpgEntry) =
        com.faouzi.tv.util.ReplayUrl.build(creds.server, creds.user, creds.pass, streamId, e.startRaw, e.start, e.end)

    private fun b64(s: String): String = try {
        String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8)
    } catch (e: Exception) { s }

    private fun firstImage(v: Any?): String? = when (v) {
        is JSONArray -> (0 until v.length()).map { v.optString(it) }.firstOrNull { it.startsWith("http") }
        is String -> v.takeIf { it.startsWith("http") }
        else -> null
    }

    // ---------- Lecture en flux des gros fichiers JSON ----------

    /**
     * Compte les éléments valides (ayant [idKey]) d'un fichier téléchargé. -1 si le fichier est illisible ou tronqué
     * (page d'erreur, coupure réseau…) : il ne doit alors pas remplacer la liste enregistrée.
     */
    fun countItems(file: File, idKey: String): Int = try {
        var n = 0
        readArrayStrict(file) { m -> if (!m[idKey].isNullOrBlank()) n++ }
        n
    } catch (e: Exception) { -1 }

    /** Comme [countItems], mais compte ce qui a pu être lu d'une liste coupée en route. */
    fun countItemsPartial(file: File, idKey: String): Int {
        var n = 0
        readArray(file) { m -> if (!m[idKey].isNullOrBlank()) n++ }
        return n
    }

    fun parseCategories(file: File, type: ContentType): List<Category> {
        val out = ArrayList<Category>()
        readArray(file) { m ->
            val id = m["category_id"] ?: return@readArray
            val name = m["category_name"] ?: ""
            out += Category(id, name, type, Tags.langOf(name), Tags.cleanName(name))
        }
        return out
    }

    fun parseLive(file: File): List<LiveChannel> {
        val out = ArrayList<LiveChannel>()
        readArray(file) { m ->
            val id = m["stream_id"]?.toIntOrNull() ?: return@readArray
            out += LiveChannel(
                id = id,
                num = m["num"]?.toIntOrNull() ?: 0,
                name = m["name"] ?: "",
                icon = m["stream_icon"]?.takeIf { it.startsWith("http") },
                categoryId = m["category_id"] ?: "",
                epgId = m["epg_channel_id"],
                archiveDays = if (m["tv_archive"]?.trim() == "1") (m["tv_archive_duration"]?.trim()?.toIntOrNull() ?: 7).coerceIn(1, 30) else 0,
            )
        }
        return out
    }

    fun parseMovies(file: File): List<VodItem> {
        val out = ArrayList<VodItem>()
        readArray(file) { m ->
            val id = m["stream_id"]?.toIntOrNull() ?: return@readArray
            out += VodItem(
                type = ContentType.MOVIE, id = id, name = m["name"] ?: "",
                image = m["stream_icon"]?.takeIf { it.startsWith("http") },
                backdrop = null,
                categoryId = m["category_id"] ?: "",
                rating = rating(m),
                added = m["added"]?.toLongOrNull() ?: 0L,
                ext = m["container_extension"] ?: "mp4",
                genre = m["genre"] ?: "", plot = m["plot"] ?: "",
                year = (m["year"] ?: m["releasedate"] ?: "").take(4),
            )
        }
        return out
    }

    fun parseSeries(file: File): List<VodItem> {
        val out = ArrayList<VodItem>()
        readArray(file) { m ->
            val id = m["series_id"]?.toIntOrNull() ?: return@readArray
            out += VodItem(
                type = ContentType.SERIES, id = id, name = m["name"] ?: "",
                image = m["cover"]?.takeIf { it.startsWith("http") },
                backdrop = m["backdrop_path"]?.takeIf { it.startsWith("http") },
                categoryId = m["category_id"] ?: "",
                rating = rating(m),
                added = m["last_modified"]?.toLongOrNull() ?: 0L,
                ext = "",
                genre = m["genre"] ?: "", plot = m["plot"] ?: "",
                year = (m["year"] ?: m["releaseDate"] ?: "").take(4),
            )
        }
        return out
    }

    private fun rating(m: Map<String, String>): Double {
        val r = m["rating"]?.toDoubleOrNull() ?: 0.0
        if (r > 0) return r.coerceAtMost(10.0)
        val r5 = m["rating_5based"]?.toDoubleOrNull() ?: 0.0
        return (r5 * 2).coerceAtMost(10.0)
    }

    /** Parcourt un tableau JSON d'objets ; chaque objet est réduit à ses valeurs simples (et 1re chaîne des tableaux). */
    private fun readArray(file: File, onItem: (Map<String, String>) -> Unit) {
        if (!file.exists()) return
        // Un fichier abîmé ou tronqué ne doit pas bloquer l'app : on garde ce qui a été lu
        try { readArrayStrict(file, onItem) } catch (e: Exception) { android.util.Log.w("FaouziTV", "Lecture ${file.name}", e) }
    }

    private fun readArrayStrict(file: File, onItem: (Map<String, String>) -> Unit) {
        JsonReader(InputStreamReader(file.inputStream().buffered(), Charsets.UTF_8)).use { r ->
            r.isLenient = true
            if (r.peek() != JsonToken.BEGIN_ARRAY) {
                // Certains serveurs renvoient un objet {"1":{...},"2":{...}}
                if (r.peek() == JsonToken.BEGIN_OBJECT) {
                    r.beginObject()
                    while (r.hasNext()) {
                        r.nextName()
                        if (r.peek() == JsonToken.BEGIN_OBJECT) onItem(readObject(r)) else r.skipValue()
                    }
                    r.endObject()
                }
                return
            }
            r.beginArray()
            while (r.hasNext()) {
                if (r.peek() == JsonToken.BEGIN_OBJECT) {
                    try { onItem(readObject(r)) } catch (e: IllegalStateException) { }
                } else r.skipValue()
            }
            r.endArray()
        }
    }

    private fun readObject(r: JsonReader): Map<String, String> {
        val m = HashMap<String, String>(24)
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            when (r.peek()) {
                JsonToken.STRING, JsonToken.NUMBER -> m[name] = r.nextString()
                JsonToken.BOOLEAN -> m[name] = r.nextBoolean().toString()
                JsonToken.NULL -> r.nextNull()
                JsonToken.BEGIN_ARRAY -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        if (r.peek() == JsonToken.STRING && !m.containsKey(name)) m[name] = r.nextString() else r.skipValue()
                    }
                    r.endArray()
                }
                else -> r.skipValue()
            }
        }
        r.endObject()
        return m
    }
}

private fun JSONObject.str(k: String): String {
    val v = opt(k) ?: return ""
    if (v == JSONObject.NULL) return ""
    return v.toString().let { if (it == "null") "" else it }
}
