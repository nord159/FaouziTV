package com.faouzi.tv.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject

/** Position de lecture d'un film, d'un épisode, ou « épisode en cours » d'une série. */
data class Progress(
    val key: String,
    val title: String,
    val image: String?,
    val position: Long,
    val duration: Long,
    val updatedAt: Long,
    val seriesId: Int = 0,
    val episodeId: String = "",
    val season: Int = 0,
    val episodeNum: Int = 0,
    val ext: String = "",
    val categoryId: String = "",
) {
    val fraction: Float get() = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

    fun toJson() = JSONObject().apply {
        put("k", key); put("t", title); put("i", image ?: ""); put("p", position); put("d", duration); put("u", updatedAt)
        put("s", seriesId); put("e", episodeId); put("sn", season); put("en", episodeNum); put("x", ext); put("c", categoryId)
    }

    companion object {
        fun from(o: JSONObject) = Progress(
            o.optString("k"), o.optString("t"), o.optString("i").ifBlank { null }, o.optLong("p"), o.optLong("d"), o.optLong("u"),
            o.optInt("s"), o.optString("e"), o.optInt("sn"), o.optInt("en"), o.optString("x"), o.optString("c"),
        )
    }
}

class UserStore(context: Context) {
    private val sp = context.getSharedPreferences("faouzitv", Context.MODE_PRIVATE)

    /**
     * Les collections sont thread-safe : l'accueil est calculé en arrière-plan pendant que le lecteur enregistre.
     * Incrémenté à chaque modification : l'interface se recalcule. */
    var revision by mutableIntStateOf(0)
        private set

    private fun changed() { revision++ }
    /** Force l'actualisation des écrans (après une synchro). */
    fun touch() = changed()

    // ---------- Compte ----------
    var credentials: Credentials?
        get() {
            val s = sp.getString("server", null) ?: return null
            // Sans espaces (anciennes saisies avec un espace en trop)
            val ws = Regex("\\s+")
            return Credentials(s.replace(ws, ""), sp.getString("user", "")!!.replace(ws, ""), sp.getString("pass", "")!!.replace(ws, ""))
        }
        set(v) {
            sp.edit().apply {
                if (v == null) { remove("server"); remove("user"); remove("pass") } else {
                    putString("server", v.server); putString("user", v.user); putString("pass", v.pass)
                }
            }.apply()
            changed()
        }

    /** Nom affiché (« Continuer à regarder pour … »). */
    var profileName: String
        get() = sp.getString("profileName", "Faouzi")!!
        set(v) { sp.edit().putString("profileName", v).apply(); changed() }

    /** Ordre choisi pour une liste (« live » = groupes du Direct, « genres » = rangées de genres des films / séries). Vide = ordre d'origine. */
    fun order(kind: String): List<String> = sp.getString("order_$kind", "")!!.split('\n').filter { it.isNotEmpty() }
    fun setOrder(kind: String, keys: List<String>) {
        sp.edit().putString("order_$kind", keys.joinToString("\n")).apply(); changed()
    }

    /** Direct : ouvrir tout seul la chaîne dans VLC / MX Player quand l'image reste bloquée malgré les relances. */
    var autoExternalPlayer: Boolean
        get() = sp.getBoolean("autoExternal", true)
        set(v) { sp.edit().putBoolean("autoExternal", v).apply(); changed() }

    /** Format de l'image (films, séries et direct) : 0 = origine, 1 = zoom (sans bandes noires), 2 = étiré. */
    private var videoFormatState by mutableIntStateOf(sp.getInt("videoFormat", 0))
    var videoFormat: Int
        get() = videoFormatState
        set(v) { val f = com.faouzi.tv.util.VideoFormat.clamp(v); sp.edit().putInt("videoFormat", f).apply(); videoFormatState = f }

    /** Taille des sous-titres : 0.8 (petit), 1.0 (moyen), 1.3 (grand). */
    var subtitleScale: Float
        get() = sp.getFloat("subScale", 1f)
        set(v) { sp.edit().putFloat("subScale", v).apply(); changed() }

    /** Taille de l'interface : 1.0 (normal) ou 1.15 (grand). */
    var uiScale: Float
        get() = sp.getFloat("uiScale", 1f)
        set(v) { sp.edit().putFloat("uiScale", v).apply(); changed() }

    /** Date d'expiration de l'abonnement (secondes), 0 si inconnue. */
    var expiry: Long
        get() = sp.getLong("expiry", 0)
        set(v) { sp.edit().putLong("expiry", v).apply() }

    var onboardingDone: Boolean
        get() = sp.getBoolean("onboarding", false)
        set(v) { sp.edit().putBoolean("onboarding", v).apply(); changed() }

    /** Mode nuit (son compressé) pour films et séries. */
    var nightMode: Boolean
        get() = sp.getBoolean("nightMode", false)
        set(v) { sp.edit().putBoolean("nightMode", v).apply() }

    /** "auto", "ts" ou "hls" */
    var streamFormat: String
        get() = sp.getString("format", "auto")!!
        set(v) { sp.edit().putString("format", v).apply(); changed() }

    /** Mode facultatif, jamais activé par défaut au premier lancement. */
    var stableLive: Boolean
        get() = sp.getBoolean("stableLive90", false)
        set(v) { sp.edit().putBoolean("stableLive90", v).apply(); changed() }

    // Gardés en mémoire : lus des milliers de fois pour trier le catalogue
    private var langsCache: Set<String> = sp.getStringSet("langs", null)?.toSet() ?: Tags.defaultLangs
    private var genresCache: Set<String> = sp.getStringSet("genres", emptySet())!!.toSet()
    private var hiddenCache: Set<String> = sp.getStringSet("hidden", emptySet())!!.toSet()

    var languages: Set<String>
        get() = langsCache
        set(v) { langsCache = v.toSet(); sp.edit().putStringSet("langs", v).apply(); changed() }

    var genres: Set<String>
        get() = genresCache
        set(v) { genresCache = v.toSet(); sp.edit().putStringSet("genres", v).apply(); changed() }

    var hiddenCategories: Set<String>
        get() = hiddenCache
        set(v) { hiddenCache = v.toSet(); sp.edit().putStringSet("hidden", v).apply(); changed() }

    fun isHidden(c: Category) = hiddenCategories.contains(c.key)

    /** Catégories adultes déjà masquées automatiquement (si tu en réaffiches une, elle n'est plus remasquée). */
    var adultAutoHidden: Set<String>
        get() = sp.getStringSet("adultAuto", emptySet())!!.toSet()
        set(v) { sp.edit().putStringSet("adultAuto", HashSet(v)).apply() }

    var lastLiveChannel: Int
        get() = sp.getInt("lastLive", -1)
        set(v) { sp.edit().putInt("lastLive", v).apply() }

    /** Copie de la dernière chaîne regardée : au lancement, elle démarre avant même que la liste des chaînes soit lue. */
    var lastLiveSnapshot: LiveChannel?
        get() = try {
            sp.getString("lastLiveSnap", null)?.let { org.json.JSONObject(it) }?.let { o ->
                LiveChannel(o.getInt("id"), o.optInt("num"), o.optString("name"), o.optString("icon").ifEmpty { null },
                    o.optString("cat"), o.optString("epg").ifEmpty { null })
            }?.takeIf { it.id == lastLiveChannel }
        } catch (e: Exception) { null }
        set(v) {
            val o = v?.let { org.json.JSONObject().put("id", it.id).put("num", it.num).put("name", it.name)
                .put("icon", it.icon ?: "").put("cat", it.categoryId).put("epg", it.epgId ?: "") }
            sp.edit().putString("lastLiveSnap", o?.toString()).apply()
        }

    /**
     * Vrai pendant les 15 premières secondes d'un démarrage sur la dernière chaîne. S'il est encore vrai au lancement
     * suivant, l'app s'est arrêtée pendant ce démarrage : on ouvre l'Accueil au lieu de replanter en boucle.
     * Écrit tout de suite (commit) pour survivre à un plantage.
     */
    var liveBootPending: Boolean
        get() = sp.getBoolean("liveBootPending", false)
        set(v) { sp.edit().putBoolean("liveBootPending", v).commit() }

    var lastLiveGroup: String
        get() = sp.getString("lastLiveGroup", "")!!
        set(v) { sp.edit().putString("lastLiveGroup", v).apply() }

    /** Dernières chaînes regardées (la plus récente en premier), sans recalculer l'écran pendant le zapping. */
    val recentChannels: List<Int>
        get() = sp.getString("recentLive", "")!!.split(',').mapNotNull { it.toIntOrNull() }

    fun addRecentChannel(id: Int) {
        val l = (listOf(id) + recentChannels.filter { it != id }).take(12)
        sp.edit().putString("recentLive", l.joinToString(",")).apply()
    }

    /** Recherches récentes (la plus récente en premier). */
    val recentSearches: List<String>
        get() = try { JSONArray(sp.getString("recentSearches", "[]")).let { a -> (0 until a.length()).map { a.getString(it) } } } catch (e: Exception) { emptyList() }

    fun addRecentSearch(q: String) {
        val t = q.trim(); if (t.length < 2) return
        val l = (listOf(t) + recentSearches.filter { !it.equals(t, true) }).take(8)
        sp.edit().putString("recentSearches", JSONArray(l).toString()).apply()
    }

    var lastRefresh: Long
        get() = sp.getLong("lastRefresh", 0)
        set(v) { sp.edit().putLong("lastRefresh", v).apply() }

    // ---------- Favoris ----------

    private val favorites: ConcurrentHashMap<String, Long> = loadMap("favs")
    // Dates de suppression (favori retiré, reprise retirée, « pas vu ») et de « vu » : servent à la synchronisation
    // entre Fire TV pour savoir quelle action est la plus récente
    private val favDel: ConcurrentHashMap<String, Long> = loadMap("favDel")
    private val progDel: ConcurrentHashMap<String, Long> = loadMap("progDel")
    private val finTs: ConcurrentHashMap<String, Long> = loadMap("finTs")
    private val finDel: ConcurrentHashMap<String, Long> = loadMap("finDel")

    fun isFavorite(key: String) = favorites.containsKey(key)

    fun toggleFavorite(key: String): Boolean {
        val t = System.currentTimeMillis()
        val now = if (favorites.remove(key) == null) { favorites[key] = t; favDel.remove(key); true } else { favDel[key] = t; false }
        saveMap("favs", favorites); saveMap("favDel", favDel); changed()
        return now
    }

    /** Clés de favoris, dernier ajouté en premier. */
    fun favoriteKeys(prefix: String): List<String> =
        favorites.entries.filter { it.key.startsWith("$prefix:") }.sortedByDescending { it.value }.map { it.key }

    // ---------- Progression ----------
    private val progress: ConcurrentHashMap<String, Progress> = ConcurrentHashMap<String, Progress>().also { m ->
        val arr = try { JSONArray(sp.getString("progress", "[]")) } catch (e: Exception) { JSONArray() }
        for (i in 0 until arr.length()) Progress.from(arr.getJSONObject(i)).let { m[it.key] = it }
    }
    private val finished: MutableSet<String> = ConcurrentHashMap.newKeySet<String>().apply { addAll(sp.getStringSet("finished", emptySet())!!) }

    private fun saveProgress() {
        val arr = JSONArray()
        progress.values.sortedByDescending { it.updatedAt }.take(3000).forEach { arr.put(it.toJson()) }
        sp.edit().putString("progress", arr.toString()).putStringSet("finished", HashSet(finished)).apply()
        saveMap("progDel", progDel); saveMap("finTs", finTs); saveMap("finDel", finDel)
        changed()
    }

    fun progressOf(key: String): Progress? = progress[key]
    fun isFinished(key: String) = finished.contains(key)

    /** « Continuer à regarder » : films en cours + séries (épisode en cours), dernier regardé en premier. */
    fun continueWatching(type: ContentType): List<Progress> =
        progress.values.filter { it.key.startsWith("${type.key}:") }.sortedByDescending { it.updatedAt }

    /** « Marquer comme vu » / « pas vu ». */
    fun setWatched(key: String, watched: Boolean) {
        val t = System.currentTimeMillis()
        if (watched) markFinished(key, t) else { finished.remove(key); finTs.remove(key); finDel[key] = t }
        dropProgress(key, t)
        saveProgress()
    }

    /** Version d'un film qui marche à la place d'une version en panne (retenue pour la fois suivante). */
    fun fallbackFor(movieId: Int): Int? = sp.getInt("fallback:$movieId", 0).takeIf { it > 0 }
    fun setFallback(movieId: Int, workingId: Int) { sp.edit().putInt("fallback:$movieId", workingId).apply() }
    fun clearFallback(movieId: Int) { if (sp.contains("fallback:$movieId")) sp.edit().remove("fallback:$movieId").apply() }

    /** « Retirer de Continuer à regarder ». */
    fun removeFromContinue(key: String) { dropProgress(key, System.currentTimeMillis()); saveProgress() }

    private fun dropProgress(key: String, t: Long) { if (progress.remove(key) != null) progDel[key] = t }
    private fun markFinished(key: String, t: Long) { finished.add(key); finTs[key] = t; finDel.remove(key) }

    /** 👍 donné à la main (le simple fait de regarder ne coche pas le bouton). */
    fun isLiked(key: String) = liked.contains(key)

    /** Efface l'historique (positions, vus, goûts appris). Garde Ma liste et les réglages. */
    fun clearHistory() {
        val t = System.currentTimeMillis()
        progress.keys.forEach { progDel[it] = t }; finished.forEach { finDel[it] = t }; finTs.clear()
        progress.clear(); finished.clear(); catLikes.clear(); genreLikes.clear(); langLikes.clear(); credited.clear(); liked.clear(); sp.edit().remove("liked").apply()
        saveMap("catLikes", catLikes); saveMap("genreLikes", genreLikes); saveMap("langLikes", langLikes)
        sp.edit().putStringSet("credited", HashSet(credited)).apply()
        saveProgress()
    }

    fun saveMovieProgress(item: VodItem, position: Long, duration: Long) {
        val key = item.key
        if (duration > 0 && position > duration * 0.92) {
            val t = System.currentTimeMillis()
            dropProgress(key, t); markFinished(key, t)
        } else if (position > 15_000) {
            progress[key] = Progress(key, item.name, item.image, position, duration, System.currentTimeMillis(), categoryId = item.categoryId)
        }
        saveProgress()
    }

    fun saveEpisodeProgress(series: VodItem, ep: Episode, next: Episode?, position: Long, duration: Long) {
        val epKey = "ep:${ep.id}"
        val seriesKey = series.key
        val now = System.currentTimeMillis()
        val done = duration > 0 && position > duration * 0.92
        if (done) {
            markFinished(epKey, now)
            progress[epKey] = Progress(epKey, ep.title, ep.image, duration, duration, now)
            if (next != null) {
                progress[seriesKey] = Progress(seriesKey, series.name, series.image, 0, 0, now, series.id, next.id, next.season, next.episodeNum, next.ext, series.categoryId)
            } else dropProgress(seriesKey, now)
        } else if (position > 15_000) {
            progress[epKey] = Progress(epKey, ep.title, ep.image, position, duration, now)
            progress[seriesKey] = Progress(seriesKey, series.name, series.image, position, duration, now, series.id, ep.id, ep.season, ep.episodeNum, ep.ext, series.categoryId)
        }
        saveProgress()
    }

    // ---------- Goûts (appris de l'historique, jamais de signal négatif) ----------
    private val catLikes: ConcurrentHashMap<String, Long> = loadMap("catLikes")
    private val genreLikes: ConcurrentHashMap<String, Long> = loadMap("genreLikes")
    private val langLikes: ConcurrentHashMap<String, Long> = loadMap("langLikes")
    private val credited: MutableSet<String> = ConcurrentHashMap.newKeySet<String>().apply { addAll(sp.getStringSet("credited", emptySet())!!) }
    private val liked: MutableSet<String> = ConcurrentHashMap.newKeySet<String>().apply { addAll(sp.getStringSet("liked", emptySet())!!) }

    fun catLike(catKey: String) = catLikes[catKey] ?: 0L
    fun genreLike(g: String) = genreLikes[g] ?: 0L
    fun langLike(l: String) = langLikes[l] ?: 0L

    /** Appelé quand un titre a été regardé plus de 10 minutes. */
    fun creditLike(itemKey: String, category: Category?, genres: Set<String>) {
        if (!credited.add(itemKey)) return
        addTaste(category, genres, 1L)
    }

    /** 👍 « J'aime » : pèse 3 fois plus qu'un titre simplement regardé dans les recommandations. */
    fun like(itemKey: String, category: Category?, genres: Set<String>) {
        if (!liked.add(itemKey)) return
        sp.edit().putStringSet("liked", HashSet(liked)).apply()
        // Déjà compté parce qu'il a été regardé : on ajoute la différence
        addTaste(category, genres, if (credited.add(itemKey)) 3L else 2L)
    }

    private fun addTaste(category: Category?, genres: Set<String>, w: Long) {
        category?.let {
            catLikes[it.key] = (catLikes[it.key] ?: 0) + w
            langLikes[it.lang] = (langLikes[it.lang] ?: 0) + w
        }
        genres.forEach { genreLikes[it] = (genreLikes[it] ?: 0) + w }
        saveMap("catLikes", catLikes); saveMap("genreLikes", genreLikes); saveMap("langLikes", langLikes)
        sp.edit().putStringSet("credited", HashSet(credited)).apply()
        changed()
    }

    /** Langues utilisées pour l'accueil : choisies + celles regardées régulièrement (3 titres ou plus). */
    /**
     * Langues mises en avant : celles choisies dans Réglages, plus celles que tu regardes souvent
     * (3 fois ou plus), mais seulement parmi français / anglais (pas de suggestions dans d'autres langues).
     */
    fun effectiveLanguages(): Set<String> = languages + langLikes.filter { it.value >= 3 && it.key in learnable }.keys

    private val learnable = setOf("FR", "EN", "VOSTFR", "MULTI", "")

    fun hasTasteSignal() = genres.isNotEmpty() || catLikes.isNotEmpty() || genreLikes.isNotEmpty()

    // ---------- « Nouvel épisode » ----------
    private val seriesSeen: ConcurrentHashMap<String, Long> = loadMap("seriesSeen")

    /** Retient la date de mise à jour de la série au moment où tu l'as ouverte ou regardée. */
    fun markSeriesSeen(item: VodItem) {
        if (item.type != ContentType.SERIES || item.added <= 0) return
        if ((seriesSeen[item.key] ?: -1L) >= item.added) return
        seriesSeen[item.key] = item.added
        saveMap("seriesSeen", seriesSeen); changed()
    }

    /** Vrai si la série a été mise à jour par le fournisseur depuis ta dernière visite. */
    fun hasNewEpisode(item: VodItem): Boolean {
        val seen = seriesSeen[item.key] ?: return false
        return item.type == ContentType.SERIES && item.added > seen
    }

    // ---------- Langue audio / sous-titres retenue par série ----------
    private val seriesTracks: JSONObject = try { JSONObject(sp.getString("seriesTracks", "{}")!!) } catch (e: Exception) { JSONObject() }

    /** Choix mémorisé pour une série : langue audio, et langue des sous-titres (« off » = désactivés). */
    @Synchronized fun seriesTrack(seriesId: Int, kind: String): String? =
        seriesTracks.optJSONObject(seriesId.toString())?.optString(kind)?.ifBlank { null }

    @Synchronized fun setSeriesTrack(seriesId: Int, kind: String, value: String) {
        val o = seriesTracks.optJSONObject(seriesId.toString()) ?: JSONObject().also { seriesTracks.put(seriesId.toString(), it) }
        o.put(kind, value)
        sp.edit().putString("seriesTracks", seriesTracks.toString()).apply()
    }

    // ---------- Qualité choisie pour une chaîne en plusieurs versions ----------
    private val liveVariants: JSONObject = try { JSONObject(sp.getString("liveVariants", "{}")!!) } catch (e: Exception) { JSONObject() }

    /** Id de la version préférée (ex. TF1 HD plutôt que TF1 FHD), par nom de chaîne simplifié. */
    @Synchronized fun liveVariant(base: String): Int? = liveVariants.optInt(base, 0).takeIf { it != 0 }

    @Synchronized fun setLiveVariant(base: String, channelId: Int) {
        liveVariants.put(base, channelId)
        sp.edit().putString("liveVariants", liveVariants.toString()).apply()
        changed()
    }

    // ---------- Outils ----------
    private fun loadMap(name: String): ConcurrentHashMap<String, Long> {
        val m = ConcurrentHashMap<String, Long>()
        try {
            val o = JSONObject(sp.getString(name, "{}")!!)
            o.keys().forEach { m[it] = o.optLong(it) }
        } catch (e: Exception) { }
        return m
    }

    private fun saveMap(name: String, m: Map<String, Long>) {
        val o = JSONObject(); m.forEach { (k, v) -> o.put(k, v) }
        sp.edit().putString(name, o.toString()).apply()
    }

    /** Clé TMDB (titres et résumés en français), saisie depuis le téléphone. Jamais dans le code. */
    var tmdbKey: String
        get() = sp.getString("tmdbKey", "")!!
        set(v) { sp.edit().putString("tmdbKey", v).apply(); changed() }

    /** Sous-titres français OpenSubtitles : clé d'API + compte gratuit, saisis depuis le téléphone. Jamais dans le code. */
    var subsKey: String
        get() = sp.getString("subsKey", "")!!
        set(v) { sp.edit().putString("subsKey", v).apply(); changed() }
    var subsUser: String
        get() = sp.getString("subsUser", "")!!
        set(v) { sp.edit().putString("subsUser", v).apply() }
    var subsPass: String
        get() = sp.getString("subsPass", "")!!
        set(v) { sp.edit().putString("subsPass", v).apply() }
    val subsReady: Boolean get() = subsKey.isNotBlank() && subsUser.isNotBlank()
    /** Décalage (ms) des sous-titres téléchargés, retenu pour chaque film / épisode. */
    fun subOffset(mediaKey: String): Long = sp.getLong("subOff:$mediaKey", 0L)
    fun setSubOffset(mediaKey: String, ms: Long) { if (mediaKey.isNotEmpty()) sp.edit().putLong("subOff:$mediaKey", ms).apply() }

    // ---------- Synchronisation entre Fire TV (Ma liste, favoris, vus, reprise) ----------
    /** Jeton GitHub (droit « gist » seulement), saisi depuis le téléphone. Jamais dans le code. */
    var syncToken: String
        get() = sp.getString("syncToken", "")!!
        set(v) { sp.edit().putString("syncToken", v).apply(); changed() }

    var syncGistId: String
        get() = sp.getString("syncGist", "")!!
        set(v) { sp.edit().putString("syncGist", v).apply() }

    var lastSync: Long
        get() = sp.getLong("lastSync", 0)
        set(v) { sp.edit().putLong("lastSync", v).apply() }

    /** État partagé, clés triées (même texte pour le même contenu). */
    @Synchronized fun exportSync(): JSONObject {
        val cut = System.currentTimeMillis() - 120L * 86400_000
        fun m(src: Map<String, Long>, prune: Boolean = false) =
            JSONObject().also { o -> src.entries.filter { !prune || it.value > cut }.sortedBy { it.key }.forEach { o.put(it.key, it.value) } }
        val prog = JSONArray()
        progress.values.sortedByDescending { it.updatedAt }.take(600).sortedBy { it.key }.forEach { prog.put(it.toJson()) }
        return JSONObject().apply {
            put("v", 1)
            put("fav", m(favorites)); put("favDel", m(favDel, true))
            put("prog", prog); put("progDel", m(progDel, true))
            put("fin", m(finished.associateWith { finTs[it] ?: 1L })); put("finDel", m(finDel, true))
            put("seen", m(seriesSeen))
        }
    }

    /**
     * Fusionne l'état d'une autre Fire TV : pour chaque titre, l'action la plus récente gagne
     * (ajout ou retrait de Ma liste, position de lecture, vu / pas vu). Renvoie vrai si quelque chose a changé ici.
     */
    @Synchronized fun mergeSync(remote: JSONObject): Boolean {
        fun map(name: String): Map<String, Long> {
            val o = remote.optJSONObject(name) ?: return emptyMap()
            return o.keys().asSequence().associateWith { o.optLong(it) }
        }
        var changedHere = false
        // Présence / absence datées (Ma liste, vus)
        fun mergeSet(
            rAdd: Map<String, Long>, rDel: Map<String, Long>,
            has: (String) -> Boolean, addTs: (String) -> Long?, delTs: MutableMap<String, Long>,
            add: (String, Long) -> Unit, remove: (String) -> Unit,
        ) {
            for (k in rAdd.keys + rDel.keys) {
                val a = maxOf(rAdd[k] ?: 0L, addTs(k) ?: 0L)
                val d = maxOf(rDel[k] ?: 0L, delTs[k] ?: 0L)
                if (a > d) {
                    if (!has(k) || (addTs(k) ?: 0L) < a) { add(k, a); changedHere = true }
                    delTs.remove(k)
                } else if (d > 0) {
                    if (has(k)) { remove(k); changedHere = true }
                    if ((delTs[k] ?: 0L) < d) delTs[k] = d
                }
            }
        }
        mergeSet(map("fav"), map("favDel"), { favorites.containsKey(it) }, { favorites[it] }, favDel,
            { k, t -> favorites[k] = t }, { favorites.remove(it) })
        mergeSet(map("fin"), map("finDel"), { finished.contains(it) }, { if (finished.contains(it)) finTs[it] ?: 1L else null }, finDel,
            { k, t -> finished.add(k); finTs[k] = t }, { finished.remove(it); finTs.remove(it) })
        // Reprise de lecture : la position la plus récente gagne, sauf si retirée après
        val rProg = remote.optJSONArray("prog") ?: JSONArray()
        val rDel = map("progDel")
        for (i in 0 until rProg.length()) {
            val p = Progress.from(rProg.optJSONObject(i) ?: continue)
            if (p.key.isBlank()) continue
            val del = maxOf(rDel[p.key] ?: 0L, progDel[p.key] ?: 0L)
            val mine = progress[p.key]
            if (p.updatedAt > del && (mine == null || mine.updatedAt < p.updatedAt)) { progress[p.key] = p; changedHere = true }
        }
        for ((k, d) in rDel) {
            if ((progDel[k] ?: 0L) < d) progDel[k] = d
            val mine = progress[k]
            if (mine != null && mine.updatedAt <= d) { progress.remove(k); changedHere = true }
        }
        for ((k, v) in map("seen")) if ((seriesSeen[k] ?: 0L) < v) { seriesSeen[k] = v; changedHere = true }
        saveMap("favs", favorites); saveMap("favDel", favDel); saveMap("seriesSeen", seriesSeen)
        saveProgress()
        return changedHere
    }

    fun clearAccount() {
        sp.edit().clear().apply()
        langsCache = Tags.defaultLangs; genresCache = emptySet(); hiddenCache = emptySet()
        favorites.clear(); progress.clear(); finished.clear(); catLikes.clear(); genreLikes.clear(); langLikes.clear(); credited.clear(); liked.clear(); sp.edit().remove("liked").apply()
        changed()
    }
}
