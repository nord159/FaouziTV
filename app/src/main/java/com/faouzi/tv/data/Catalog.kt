package com.faouzi.tv.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import com.faouzi.tv.util.ChannelSort
import com.faouzi.tv.util.LangGuess
import com.faouzi.tv.util.CatalogGuard
import com.faouzi.tv.util.SearchMatch
import com.faouzi.tv.util.IdIndex
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** Catalogue en mémoire + cache disque des listes du fournisseur. */
class Catalog(private val context: Context, private val store: UserStore) {

    var api: XtreamApi? = null
        private set

    var version by mutableIntStateOf(0)
        private set

    var liveCategories: List<Category> = emptyList(); private set
    var movieCategories: List<Category> = emptyList(); private set
    var seriesCategories: List<Category> = emptyList(); private set
    var channels: List<LiveChannel> = emptyList(); private set
    var movies: List<VodItem> = emptyList(); private set
    var series: List<VodItem> = emptyList(); private set

    private var channelById: IdIndex<LiveChannel> = IdIndex.empty()
    private var movieById: IdIndex<VodItem> = IdIndex.empty()
    private var seriesById: IdIndex<VodItem> = IdIndex.empty()
    private var catByKey: Map<String, Category> = emptyMap()
    /** Index de recherche : nom simplifié (sans espaces) et objet au même rang. */
    private var searchNames: Array<String> = emptyArray()
    private var searchObjs: Array<Any> = emptyArray()
    /** Index des chaînes seules, fait à la première recherche si l'index complet n'est pas prêt : la recherche
     *  trouve les chaînes même si les films et séries sont encore en chargement (ou n'ont pas pu être chargés). */
    @Volatile private var liveIndex: Triple<List<LiveChannel>, Array<String>, Array<Any>>? = null
    private fun liveOnlyIndex(): Pair<Array<String>, Array<Any>> {
        val chs = channels
        liveIndex?.let { if (it.first === chs) return it.second to it.third }
        val names = Array(chs.size) { SearchMatch.compact(SearchMatch.simplify(chs[it].name)) }
        val objs = Array<Any>(chs.size) { chs[it] }
        liveIndex = Triple(chs, names, objs)
        return names to objs
    }
    private var vodByCat: Map<String, List<VodItem>> = emptyMap()

    private val dir get() = File(context.filesDir, "catalog").apply { mkdirs() }

    private val files = listOf(
        "get_live_categories", "get_live_streams",
        "get_vod_categories", "get_vod_streams",
        "get_series_categories", "get_series",
    )

    fun setCredentials(c: Credentials?) {
        api = c?.let { XtreamApi(it) }
    }

    /** Problème non bloquant du dernier rafraîchissement (films ou séries non reçus), à afficher une fois. */
    @Volatile var refreshWarning: String? = null

    fun hasCache() = files.all { File(dir, "$it.json").exists() }

    /** Clé d'identifiant attendue dans chaque fichier (pour vérifier qu'il contient de vraies données). */
    private val idKeys = mapOf(
        "get_live_categories" to "category_id", "get_live_streams" to "stream_id",
        "get_vod_categories" to "category_id", "get_vod_streams" to "stream_id",
        "get_series_categories" to "category_id", "get_series" to "series_id",
    )

    /** Nombre d'éléments de la liste actuellement chargée (pour repérer une réponse vide ou incomplète). */
    private fun currentCount(f: String) = when (f) {
        "get_live_categories" -> liveCategories.size
        "get_live_streams" -> channels.size
        "get_vod_categories" -> movieCategories.size
        "get_vod_streams" -> movies.size
        "get_series_categories" -> seriesCategories.size
        else -> series.size
    }

    /**
     * Télécharge tout depuis le fournisseur puis recharge.
     * Les fichiers sont d'abord téléchargés à côté puis vérifiés : la liste enregistrée n'est remplacée que si
     * TOUT est arrivé complet. Une réponse vide, une page d'erreur ou une coupure gardent l'ancienne liste.
     */
    suspend fun refresh(onStep: (String) -> Unit = {}) = withContext(Dispatchers.IO) {
        val a = api ?: return@withContext
        val labels = mapOf(
            "get_live_categories" to "catégories TV", "get_live_streams" to "chaînes TV",
            "get_vod_categories" to "catégories films", "get_vod_streams" to "films",
            "get_series_categories" to "catégories séries", "get_series" to "séries",
        )
        val oldCounts = withContext(Dispatchers.Main) { files.associateWith { currentCount(it) } }
        val staged = ArrayList<Pair<File, File>>()
        try {
            refreshWarning = null
            for (f in files) {
                val dest = File(dir, "$f.json")
                val tmp = File(dir, "$f.json.new")
                // Jusqu'à 3 essais : une grosse liste (films) arrive parfois coupée en route
                var reason: String? = null
                for (attempt in 1..3) {
                    withContext(Dispatchers.Main) {
                        onStep("Téléchargement des ${labels[f]}…" + if (attempt > 1) " (essai $attempt/3)" else "")
                    }
                    reason = try {
                        a.download(f, tmp)
                        var n = a.countItems(tmp, idKeys.getValue(f))
                        // Liste coupée au dernier essai : on garde tout ce qui a pu être lu plutôt que rien
                        if (n < 0 && attempt == 3) a.countItemsPartial(tmp, idKeys.getValue(f)).let { if (it >= 50) n = it }
                        CatalogGuard.reject(labels.getValue(f), n, oldCounts[f] ?: 0)
                    } catch (e: java.io.IOException) {
                        if (attempt == 3) throw e
                        e.message ?: "erreur réseau"
                    }
                    if (reason == null) break
                    kotlinx.coroutines.delay(2000L * attempt)
                }
                if (reason == null) { staged += tmp to dest; continue }
                // Chaînes TV illisibles : on s'arrête (rien à montrer). Films / séries : on ouvre quand même
                // l'appli avec la liste précédente, ou sans films pour le moment, au lieu de tout bloquer.
                if (f.startsWith("get_live") ) throw java.io.IOException("Le fournisseur a renvoyé une $reason : ancienne liste gardée")
                tmp.delete()
                if (!dest.exists()) dest.writeText("[]")
                refreshWarning = "Le fournisseur n'a pas envoyé la ${reason} : nouvel essai plus tard (Réglages › Rafraîchir la liste)"
            }
            for ((tmp, dest) in staged) {
                if (!tmp.renameTo(dest)) { dest.delete(); tmp.renameTo(dest) }
            }
        } finally {
            files.forEach { File(dir, "$it.json.new").delete() }
        }
        store.lastRefresh = System.currentTimeMillis()
        withContext(Dispatchers.Main) { onStep("Préparation du catalogue…") }
        load()
    }

    /** Catégories films / séries masquées au dernier chargement (leurs titres ne sont pas en mémoire). */
    @Volatile private var loadedHidden: Set<String> = emptySet()

    /** Après « Masquer des catégories » : si une catégorie films / séries a été réaffichée, on recharge ses titres. */
    suspend fun reloadIfUnhidden() {
        val now = store.hiddenCategories.filter { !it.startsWith("live:") }.toSet()
        if (loadedHidden.any { it !in now }) loadVod()
    }

    /** Les films / séries sont chargés (l'accueil peut s'afficher). */
    var vodReady by mutableStateOf(false)
        private set
    var vodError by mutableStateOf<String?>(null)

    /** Charge tout le catalogue depuis le cache disque. */
    suspend fun load() {
        loadLive()
        loadVod()
    }

    /** Étape 1 (rapide) : chaînes TV, pour démarrer tout de suite sur la dernière chaîne. */
    suspend fun loadLive() = withContext(Dispatchers.Default) {
        val a = api ?: return@withContext
        coroutineScope {
            val lc = async { a.parseCategories(File(dir, "get_live_categories.json"), ContentType.LIVE) }
            val ch = async {
                val json = File(dir, "get_live_streams.json"); val bin = File(dir, "live.bin")
                (if (CatalogCache.isFresh(bin, json)) CatalogCache.readLive(bin) else null)
                    ?: a.parseLive(json).also { try { CatalogCache.writeLive(bin, it) } catch (_: Exception) { } }
            }
            // Les fournisseurs listent parfois deux fois le même id : on dédoublonne (sinon les listes plantent)
            // Copie de NORDINE : aucun contenu adulte dans l'appli (catégories et chaînes retirées, pas seulement masquées)
            val allLiveCats = lc.await().distinctBy { it.id }
            val adultLive = allLiveCats.filter { Tags.isAdult(it.name) }.mapTo(HashSet()) { it.id }
            val newLiveCats = allLiveCats.filter { it.id !in adultLive }
            val newChannels = ch.await().distinctBy { it.id }
                .filter { it.categoryId !in adultLive && !Tags.isAdultTitle(it.name) }
                .sortedWith(compareBy({ it.num == 0 }, { it.num }))
            withContext(Dispatchers.Main) {
                autoHideAdult(newLiveCats)
                liveCategories = newLiveCats
                channels = newChannels
                channelById = IdIndex.of(newChannels) { it.id }
                catByKey = (newLiveCats + movieCategories + seriesCategories).associateBy { it.key }
                version++
            }
        }
    }

    /** Étape 2 (plus lourde) : films, séries et index de recherche. */
    suspend fun loadVod() {
        try {
            vodError = null
            loadVodInner()
        } catch (e: Throwable) {
            vodError = "${e.javaClass.simpleName}: ${e.message}"
            vodReady = true
        }
    }

    private suspend fun loadVodInner() = withContext(Dispatchers.Default) {
        val a = api ?: return@withContext
        val t0 = System.currentTimeMillis()
        coroutineScope {
            val mc = async { a.parseCategories(File(dir, "get_vod_categories.json"), ContentType.MOVIE) }
            val sc = async { a.parseCategories(File(dir, "get_series_categories.json"), ContentType.SERIES) }
            // Copie de NORDINE : catégories adultes retirées (leurs films / séries ne sont jamais chargés)
            val allMovieCats = mc.await().distinctBy { it.id }
            val allSeriesCats = sc.await().distinctBy { it.id }
            val adultVod = (allMovieCats + allSeriesCats).filter { Tags.isAdult(it.name) }.mapTo(HashSet()) { it.key }
            val newMovieCats = allMovieCats.filter { it.key !in adultVod }
            val newSeriesCats = allSeriesCats.filter { it.key !in adultVod }
            val cats = (newMovieCats + newSeriesCats).associateBy { it.key }
            // Pré-calculs (titre propre, année, genres, alphabet, langue) une fois pour toutes
            val genreSets = HashMap<String, Set<String>>()
            val asianCats = HashMap<String, Boolean>()
            fun asianCat(c: Category?): Boolean = c != null && asianCats.getOrPut(c.key) { Tags.isAsian(c.name) || Tags.isAsian(c.cleanName) }
            // Mémoire : la Fire TV Stick n'a que 256 Mo pour l'app. Les petits textes répétés des milliers de fois
            // (catégorie, extension, genre, année, langue) ne sont gardés qu'une fois.
            val pool = HashMap<String, String>()
            fun one(v: String): String = pool.getOrPut(v) { v }
            // Catégories masquées (dont les adultes qui vont l'être) : leurs titres ne sont pas gardés en mémoire.
            // Ils reviennent si on réaffiche la catégorie (rechargement).
            val (hiddenNow, adultDone) = withContext(Dispatchers.Main) {
                unhideAutoAdult()
                store.hiddenCategories to store.adultAutoHidden
            }
            @Suppress("UNUSED_VARIABLE") val unused = adultDone
            val hiddenAll = hiddenNow
            loadedHidden = hiddenAll.filter { !it.startsWith("live:") }.toSet()
            fun enrich(it: VodItem): VodItem? {
                val catKey = "${it.type.key}:${it.categoryId}"
                if (catKey in hiddenAll) return null
                if (catKey in adultVod || Tags.isAdultTitle(it.name)) return null
                val c = cats[catKey]
                val title = Tags.cleanTitle(it.name)
                val gText = (c?.cleanName ?: "") + " " + it.genre
                val g = genreSets.getOrPut(gText) { Tags.genresOf(gText) }
                val latin = Tags.isLatin(title) && !LangGuess.foreign(title, it.plot)
                return it.copy(
                    categoryId = one(it.categoryId), ext = one(it.ext), genre = one(it.genre), year = one(it.year),
                    // Résumé pas gardé dans les listes (≈ 50 Mo sur un gros catalogue) : la fiche et la bannière le rechargent
                    plot = "",
                    title = if (title == it.name) it.name else one(title), yearInt = Tags.yearOf(it.name, it.year), genreIds = g,
                    latin = latin, asian = asianCat(c) || Tags.foreignOrigin(it.name), norm = Tags.normalize(title).let { n -> if (n == title) title else one(n) }, lang = one(Tags.langOfName(it.name).ifEmpty { c?.lang ?: "" }),
                )
            }
            fun searchName(title: String) = one(SearchMatch.compact(SearchMatch.simplify(title)))
            // Les calculs ci-dessus dépendent des catégories et des catégories masquées : s'ils changent,
            // le catalogue préparé n'est plus bon.
            fun sig(type: ContentType, typeCats: List<Category>) = buildString {
                append(type.key); append("|v2|noporn|") // v2 : langue lue aussi dans le nom du titre
                hiddenAll.filter { it.startsWith(type.key + ":") }.sorted().forEach { append(it); append(',') }
                append('|')
                typeCats.forEach { append(it.id); append('='); append(it.name); append(';') }
            }.let { "${it.length}:${it.hashCode()}" }
            val toWrite = ArrayList<() -> Unit>()
            // Films puis séries, l'un après l'autre. Au démarrage, on relit le catalogue déjà préparé (aucun
            // calcul) ; sinon chaque titre est préparé dès sa lecture, et le résultat est gardé pour la prochaine fois.
            fun load(type: ContentType, typeCats: List<Category>, jsonName: String, binName: String, prepName: String): Pair<List<VodItem>, List<String>> {
                val json = File(dir, jsonName); val bin = File(dir, binName); val prep = File(dir, prepName)
                val s = sig(type, typeCats)
                if (CatalogCache.isFresh(bin, json) && CatalogCache.isPrepFresh(prep, bin)) {
                    CatalogCache.readPrepared(prep, type, s) { one(it) }?.let { return it }
                }
                val list = ((if (CatalogCache.isFresh(bin, json)) CatalogCache.readVod(bin, type) { enrich(it) } else null)
                    ?: (if (type == ContentType.MOVIE) a.parseMovies(json) else a.parseSeries(json))
                        .also { try { CatalogCache.writeVod(bin, it) } catch (_: Exception) { } }
                        .mapNotNull { enrich(it) }).distinctBy { it.id }
                val names = list.map { searchName(it.title) }
                toWrite += { try { CatalogCache.writePrepared(prep, s, list, names) } catch (_: Exception) { prep.delete() } }
                return list to names
            }
            val (newMovies, movieNames) = load(ContentType.MOVIE, newMovieCats, "get_vod_streams.json", "movies.bin", "movies.prep")
            val (newSeries, seriesNames) = load(ContentType.SERIES, newSeriesCats, "get_series.json", "series.bin", "series.prep")
            val chs = withContext(Dispatchers.Main) { channels }
            val n = chs.size + newMovies.size + newSeries.size
            val idxNames = arrayOfNulls<String>(n); val idxObjs = arrayOfNulls<Any>(n)
            var k = 0
            // Même titre en VF, VOSTFR, 4K… : un seul texte gardé en mémoire
            chs.forEach { idxNames[k] = searchName(it.name); idxObjs[k++] = it }
            newMovies.forEachIndexed { j, it -> idxNames[k] = movieNames[j]; idxObjs[k++] = it }
            newSeries.forEachIndexed { j, it -> idxNames[k] = seriesNames[j]; idxObjs[k++] = it }
            @Suppress("UNCHECKED_CAST") val namesArr = idxNames as Array<String>
            @Suppress("UNCHECKED_CAST") val objsArr = idxObjs as Array<Any>
            val byCat = newMovies.groupBy { "movie:${it.categoryId}" } + newSeries.groupBy { "series:${it.categoryId}" }
            val newMovieById = IdIndex.of(newMovies) { it.id }
            val newSeriesById = IdIndex.of(newSeries) { it.id }
            withContext(Dispatchers.Main) {
                autoHideAdult(newMovieCats + newSeriesCats)
                movieCategories = newMovieCats; seriesCategories = newSeriesCats
                movies = newMovies; series = newSeries
                movieById = newMovieById
                seriesById = newSeriesById
                catByKey = (liveCategories + newMovieCats + newSeriesCats).associateBy { it.key }
                searchNames = namesArr; searchObjs = objsArr
                vodByCat = byCat
                rowCache.clear()
                vodReady = true
                version++
            }
            val rt = Runtime.getRuntime()
            android.util.Log.w("FaouziTV", "Catalogue : ${newMovies.size} films, ${newSeries.size} séries, ${chs.size} chaînes, " +
                "${hiddenAll.size} catégories masquées · mémoire ${(rt.totalMemory() - rt.freeMemory()) shr 20}/${rt.maxMemory() shr 20} Mo · " +
                "${System.currentTimeMillis() - t0} ms (${if (toWrite.isEmpty()) "déjà préparé" else "préparé maintenant"})")
            // Le catalogue préparé est écrit pour le prochain démarrage, sans gêner l'appli maintenant
            if (toWrite.isNotEmpty()) Thread({
                try { Thread.sleep(5000) } catch (_: InterruptedException) { }
                toWrite.forEach { it() }
            }, "catalogue-prep").apply { priority = Thread.MIN_PRIORITY; isDaemon = true }.start()
        }
    }

    /** Plus de masquage automatique du contenu adulte (choix de Faouzi : il cachait aussi des séries comme
     *  South Park). Les catégories masquées automatiquement par les anciennes versions sont réaffichées ;
     *  on peut toujours en masquer à la main dans Réglages. */
    private fun autoHideAdult(@Suppress("UNUSED_PARAMETER") cats: List<Category>) = unhideAutoAdult()

    private fun unhideAutoAdult() {
        val done = store.adultAutoHidden
        if (done.isEmpty()) return
        store.hiddenCategories = store.hiddenCategories - done
        store.adultAutoHidden = emptySet()
    }

    fun channel(id: Int) = channelById[id]

    /** Autres versions du même titre (VF, VOSTFR, 4K…), meilleure qualité d'abord. */
    fun versionsOf(item: VodItem): List<VodItem> {
        val all = vodItems(item.type).filter { it.norm == item.norm && it.norm.isNotEmpty() }
            .sortedWith(compareByDescending<VodItem> { rankOf(it) }.thenByDescending { Tags.quality(it.name) })
        // Les autres langues (arabe, nordique…) seulement s'il n'y a ni VF, ni VOSTFR, ni VO
        val main = all.filter { langRank(it.lang) > 0 }
        return if (main.isEmpty()) all else main + all.filter { it.id == item.id && it !in main }
    }
    /** Langue de la version (VF, VOSTFR, VO…), la VF québécoise juste après la VF de France. */
    fun rankOf(v: VodItem): Int = langRank(v.lang) * 2 - (if (v.lang == "FR" && isQuebec(v)) 1 else 0)
    fun isQuebec(v: VodItem): Boolean = Tags.isQuebec(v.name) || categoryOf(v)?.name?.let { Tags.isQuebec(it) } == true
    fun movie(id: Int) = movieById[id]
    fun seriesItem(id: Int) = seriesById[id]
    fun category(type: ContentType, id: String) = catByKey["${type.key}:$id"]
    fun categoryOf(item: VodItem) = category(item.type, item.categoryId)

    fun vodItems(type: ContentType) = if (type == ContentType.MOVIE) movies else series
    fun categories(type: ContentType) = when (type) {
        ContentType.LIVE -> liveCategories
        ContentType.MOVIE -> movieCategories
        ContentType.SERIES -> seriesCategories
    }

    fun visibleCategories(type: ContentType): List<Category> {
        val hidden = store.hiddenCategories
        return categories(type).filter { !hidden.contains(it.key) }
    }

    fun countOf(c: Category): Int = if (c.type == ContentType.LIVE) channels.count { it.categoryId == c.id } else vodByCat[c.key]?.size ?: 0

    fun itemByKey(key: String): Any? {
        val id = key.substringAfter(':').toIntOrNull() ?: return null
        return when {
            key.startsWith("live:") -> channelById[id]
            key.startsWith("movie:") -> movieById[id]
            key.startsWith("series:") -> seriesById[id]
            else -> null
        }
    }

    // ---------- TV en direct ----------

    /** Chaînes d'un groupe ("fav", "all" ou id de catégorie), favoris en tête. */
    /** Catégories TV françaises (si le fournisseur ne met aucun préfixe, tout est considéré comme français). */
    fun frenchLiveCategories(): List<Category> {
        val visible = visibleCategories(ContentType.LIVE)
        val fr = visible.filter { it.lang == "FR" }
        return if (fr.isEmpty()) visible else fr
    }

    /** Catégories TV des autres pays (rangées dans « Autres pays »). */
    fun otherLiveCategories(): List<Category> {
        val frIds = frenchLiveCategories().map { it.id }.toSet()
        return visibleCategories(ContentType.LIVE).filter { it.id !in frIds }
    }

    // Rangement des chaînes françaises (numéro TNT + thème), recalculé quand la liste change.
    private var sortChannels: List<LiveChannel>? = null
    private var sortFr: Set<String> = emptySet()
    private var tntCache: Map<Int, Int> = emptyMap()
    private var themeCache: Map<Int, ChannelSort.Theme> = emptyMap()
    /** Chaînes françaises en plusieurs versions (TF1, TF1 HD, TF1 FHD…) : nom simplifié → versions, la meilleure d'abord. */
    private var variantGroups: Map<String, List<LiveChannel>> = emptyMap()
    private var variantKeyOf: Map<Int, String> = emptyMap()

    @Synchronized private fun ensureSort() {
        val frIds = frenchLiveCategories().map { it.id }.toSet()
        if (sortChannels === channels && sortFr == frIds) return
        val catName = liveCategories.associate { it.id to it.name }
        tntCache = channels.mapNotNull { ch -> ChannelSort.tntNumber(ch.name)?.let { ch.id to it } }.toMap()
        // Thèmes seulement pour les chaînes françaises (les seules rangées par thème) : moins de mémoire
        themeCache = HashMap<Int, ChannelSort.Theme>().also { m ->
            for (ch in channels) if (ch.categoryId in frIds) m[ch.id] = ChannelSort.theme(ch.name, catName[ch.categoryId] ?: "")
        }
        val groups = channels.filter { it.categoryId in frIds }
            // Copie de NORDINE : une seule ligne par chaîne, toutes ses versions derrière (même « TF1 ² », « TF1 3 »…)
            .groupBy { ChannelSort.groupKey(it.name) }
            .filter { (k, v) -> k.isNotEmpty() && v.size > 1 }
            .mapValues { (_, v) -> v.sortedByDescending { ChannelSort.qualityRank(it.name) } }
        variantGroups = groups
        variantKeyOf = groups.flatMap { (k, v) -> v.map { it.id to k } }.toMap()
        sortChannels = channels; sortFr = frIds
    }

    fun tntOf(ch: LiveChannel): Int? { ensureSort(); return tntCache[ch.id] }
    fun themeOf(ch: LiveChannel): ChannelSort.Theme { ensureSort(); return themeCache[ch.id] ?: ChannelSort.Theme.OTHER }

    /** Autres versions de la même chaîne (elle comprise), la meilleure d'abord ; une seule si pas de doublon. */
    fun variantsOf(ch: LiveChannel): List<LiveChannel> {
        ensureSort()
        return variantKeyOf[ch.id]?.let { variantGroups[it] } ?: listOf(ch)
    }

    fun variantKey(ch: LiveChannel): String? { ensureSort(); return variantKeyOf[ch.id] }

    /** Version affichée d'une chaîne : celle choisie par l'utilisateur, sinon la meilleure. */
    private fun shown(ch: LiveChannel): LiveChannel {
        val key = variantKeyOf[ch.id] ?: return ch
        val list = variantGroups[key] ?: return ch
        val pref = store.liveVariant(key)
        return list.firstOrNull { it.id == pref } ?: list.first()
    }

    /** Une seule ligne par chaîne : les doublons disparaissent, à la place de la première version. */
    private fun dedupe(list: List<LiveChannel>): List<LiveChannel> {
        ensureSort()
        val seen = HashSet<String>()
        return list.mapNotNull { ch ->
            val key = variantKeyOf[ch.id] ?: return@mapNotNull ch
            if (seen.add(key)) shown(ch) else null
        }
    }

    /** Chaînes françaises : TNT dans l'ordre 1 → 26, puis les autres dans l'ordre du fournisseur. */
    private class FrSorted(val channels: List<LiveChannel>?, val fr: Set<String>, val rev: Int, val list: List<LiveChannel>)
    @Volatile private var frSorted: FrSorted? = null

    fun frenchChannelsSorted(): List<LiveChannel> {
        ensureSort()
        // Même liste de chaînes, mêmes réglages : déjà calculé (sinon ~57 000 chaînes parcourues à chaque groupe)
        val ch = sortChannels; val fr = sortFr; val rev = store.revision
        frSorted?.let { if (it.channels === ch && it.fr == fr && it.rev == rev) return it.list }
        return frenchChannelsSortedFresh().also { frSorted = FrSorted(ch, fr, rev, it) }
    }

    private fun frenchChannelsSortedFresh(): List<LiveChannel> {
        val fr = frenchLiveCategories().map { it.id }.toSet()
        val list = channels.filter { it.categoryId in fr }
        val (numbered, rest) = list.partition { tntCache[it.id] != null }
        return dedupe(numbered.sortedBy { tntCache[it.id] } + rest)
    }

    /** Groupes par thème qui contiennent au moins une chaîne française. */
    fun liveThemes(): List<ChannelSort.Theme> {
        val fr = frenchChannelsSorted()
        return ChannelSort.Theme.entries.filter { t ->
            if (t == ChannelSort.Theme.TNT) fr.any { tntCache[it.id] != null } else fr.any { themeCache[it.id] == t }
        }
    }

    /** Catégories « Enfants » du fournisseur (Enfant, Kids, Jeunesse…) parmi les catégories TV françaises. */
    fun kidsLiveCategories(): List<Category> = frenchLiveCategories().filter { kidsCat.containsMatchIn(it.name) }
    private val kidsCat = Regex("(?i)\\b(enfants?|kids?|jeunesse|junior|dessins? anim)")

    fun channelsOf(group: String): List<LiveChannel> {
        val base = when (group) {
            // Mêmes chaînes que la catégorie Enfants du fournisseur, dans son ordre, une ligne par chaîne
            // (doublons HD / FHD regroupés, version choisie retenue, comme partout)
            KIDS_GROUP -> kidsLiveCategories().map { it.id }.toSet().let { ids -> dedupe(channels.filter { it.categoryId in ids }) }
            "fav" -> return store.favoriteKeys("live").mapNotNull { k -> k.substringAfter(':').toIntOrNull()?.let { channelById[it] } }
            "recent" -> return store.recentChannels.mapNotNull { channelById[it] }
            "all" -> frenchChannelsSorted()
            ChannelSort.Theme.TNT.id -> frenchChannelsSorted().filter { tntOf(it) != null }
            else -> {
                val theme = ChannelSort.Theme.entries.firstOrNull { it.id == group }
                if (theme != null) frenchChannelsSorted().filter { themeOf(it) == theme }
                else dedupe(channels.filter { it.categoryId == group })
            }
        }
        val (fav, rest) = base.partition { store.isFavorite(it.key) }
        return fav + rest
    }

    // ---------- Films / séries ----------

    private val rowCache = HashMap<String, List<VodItem>>()

    fun itemsOfCategory(type: ContentType, catId: String, sort: String = "recent"): List<VodItem> {
        val cacheKey = "${type.key}:$catId:$sort"
        return rowCache.getOrPut(cacheKey) {
            val items = vodByCat["${type.key}:$catId"] ?: emptyList()
            sortItems(items, sort)
        }
    }

    fun sortItems(items: List<VodItem>, sort: String) = when (sort) {
        "rating" -> items.sortedByDescending { it.rating }
        "year" -> items.sortedWith(compareByDescending<VodItem> { it.yearInt }.thenByDescending { it.rating })
        "az" -> items.sortedBy { it.norm.ifEmpty { Tags.normalize(it.name) } }
        else -> items.sortedByDescending { it.added }
    }

    private fun langAllowed(item: VodItem, langs: Set<String>): Boolean {
        val c = categoryOf(item) ?: return langs.contains("")
        return langs.contains(c.lang) && !store.hiddenCategories.contains(c.key)
    }

    fun homeCategories(type: ContentType): List<Category> {
        val langs = store.effectiveLanguages()
        return visibleCategories(type).filter { langs.contains(it.lang) }
    }

    fun recentlyAdded(type: ContentType, limit: Int = 40): List<VodItem> {
        val langs = store.effectiveLanguages()
        return vodItems(type).asSequence().filter { langAllowed(it, langs) }
            .sortedByDescending { it.added }.take(limit).toList()
    }

    fun favorites(type: ContentType): List<VodItem> =
        store.favoriteKeys(type.key).mapNotNull { itemByKey(it) as? VodItem }

    private val genreCache = ConcurrentHashMap<String, Set<String>>()

    /** Genres d'un titre (mis en cache : le calcul est coûteux sur de gros catalogues). */
    fun genresOf(item: VodItem): Set<String> = item.genreIds

    private fun score(item: VodItem, prefGenres: Set<String> = store.genres): Double {
        val gs = genresOf(item)
        var s = 0.0
        gs.forEach { g ->
            if (prefGenres.contains(g)) s += 3.0
            s += store.genreLike(g).coerceAtMost(10) * 1.0
        }
        s += store.catLike("${item.type.key}:${item.categoryId}").coerceAtMost(10) * 1.5
        s += item.rating / 2.0
        return s
    }

    /** « Pour toi » : selon genres choisis + historique (> 10 min), sans titres déjà vus. */
    fun forYou(type: ContentType, limit: Int = 30): List<VodItem> {
        if (!store.hasTasteSignal()) return emptyList()
        val langs = store.effectiveLanguages()
        val rnd = Random(sessionSeed + type.ordinal)
        return vodItems(type).asSequence()
            .filter { langAllowed(it, langs) && it.image != null }
            .filter { !store.isFinished(it.key) && store.progressOf(it.key) == null && !store.isFavorite(it.key) }
            .map { it to score(it) + rnd.nextDouble() * 2.0 }
            .filter { it.second > 3.0 }
            .sortedByDescending { it.second }
            .take(limit).map { it.first }.toList()
    }

    /** « Surprends-moi » : un film au hasard parmi les bien notés et ceux qui collent à tes goûts, pas encore vus. */
    fun surprise(): VodItem? {
        val langs = store.effectiveLanguages()
        val pool = movies.filter {
            langAllowed(it, langs) && it.image != null && !it.asian && !store.isFinished(it.key) && (it.rating == 0.0 || it.rating >= 6.0)
        }
        if (pool.isEmpty()) return null
        val best = pool.map { it to score(it) + Random.nextDouble() * 4.0 }.sortedByDescending { it.second }.take(150)
        return best.random().first
    }

    /** Bannière : 5 titres récents (30 j), bien notés, avec image, filtrés par langues/goûts. Change à chaque lancement. */
    fun bannerItems(type: ContentType): List<VodItem> {
        val langs = store.effectiveLanguages()
        val now = System.currentTimeMillis() / 1000
        val pool = vodItems(type).filter { langAllowed(it, langs) && it.image != null }
        val recent = pool.filter { it.added > now - 30L * 86400 }
        val base = (if (recent.size >= 5) recent else pool)
            .map { it to score(it) + it.rating }
            .sortedByDescending { it.second }
            .take(25).map { it.first }
        val rnd = Random(sessionSeed + 10 + type.ordinal)
        return base.shuffled(rnd).take(5)
    }

    /**
     * Recherche : sans accents ni ponctuation (« spiderman » trouve « Spider-Man »), mots dans n'importe quel ordre,
     * 1 ou 2 fautes de frappe tolérées si rien n'est trouvé. Catégories masquées exclues, une seule version par titre
     * (VF et meilleure qualité d'abord), meilleurs résultats en tête.
     */
    fun search(query: String, limit: Int = 60): Triple<List<LiveChannel>, List<VodItem>, List<VodItem>> {
        val qs = SearchMatch.simplify(query)
        val words = SearchMatch.words(qs)
        if (SearchMatch.compact(qs).length < 2) return Triple(emptyList(), emptyList(), emptyList())
        val hidden = store.hiddenCategories
        // Index complet (chaînes + films + séries) ; sinon, en attendant, les chaînes seules
        val (names, objs) = if (searchNames.isNotEmpty()) { liveIndex = null; searchNames to searchObjs } else liveOnlyIndex()
        fun visible(obj: Any) = when (obj) {
            is LiveChannel -> !hidden.contains("live:${obj.categoryId}")
            is VodItem -> !hidden.contains("${obj.type.key}:${obj.categoryId}")
            else -> false
        }
        fun collect(test: (String) -> Boolean): List<Pair<String, Any>> {
            val out = ArrayList<Pair<String, Any>>()
            for (i in names.indices) if (test(names[i]) && visible(objs[i])) out += names[i] to objs[i]
            return out
        }
        var found = collect { SearchMatch.matches(it, words) }
        if (found.isEmpty() && words.any { SearchMatch.allowedTypos(it.length) > 0 }) {
            found = collect { SearchMatch.fuzzyMatches(it, words) }
        }
        // Le rang est calculé une seule fois par résultat (le tri le redemanderait à chaque comparaison)
        // Chaînes : pertinence (nom sans « FR: » ni « HD »), puis françaises d'abord, puis ordre TNT
        val frIds = frenchLiveCategories().map { it.id }.toSet()
        ensureSort()
        val ch = found.mapNotNull { it.second as? LiveChannel }
            .map { c ->
                val base = SearchMatch.simplify(ChannelSort.baseName(c.name))
                c to maxOf(SearchMatch.rank(SearchMatch.simplify(c.name), qs), SearchMatch.rank(base, qs))
            }
            .sortedWith(
                compareByDescending<Pair<LiveChannel, Int>> { it.second }
                    .thenByDescending { it.first.categoryId in frIds }
                    .thenBy { tntCache[it.first.id] ?: Int.MAX_VALUE }
            ).map { it.first }.let { dedupe(it) }.take(limit)
        fun vod(type: ContentType): List<VodItem> {
            val best = LinkedHashMap<String, VodItem>()
            for ((_, obj) in found) {
                val v = obj as? VodItem ?: continue
                if (v.type != type) continue
                val k = v.norm.ifEmpty { v.key }
                val prev = best[k]
                if (prev == null || preferredVersion(v, prev, isQuebec(v), isQuebec(prev))) best[k] = v
            }
            return best.values.map { it to SearchMatch.rank(SearchMatch.simplify(it.title), qs) }
                .sortedWith(
                    compareByDescending<Pair<VodItem, Int>> { it.second }
                        .thenByDescending { it.first.lang == "FR" }
                        .thenByDescending { it.first.added }
                ).take(limit).map { it.first }
        }
        return Triple(ch, vod(ContentType.MOVIE), vod(ContentType.SERIES))
    }

    /** Langues détectées dans les catégories films + séries, avec nombre de catégories. */
    fun detectedLanguages(): List<Pair<String, Int>> =
        (movieCategories + seriesCategories).groupingBy { it.lang }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key to it.value }

    // ---------- Détails (cache mémoire) ----------
    private val movieInfoCache = ConcurrentHashMap<Int, MovieInfo>()
    private val seriesInfoCache = ConcurrentHashMap<Int, SeriesInfo>()
    private val epgCache = ConcurrentHashMap<Int, Pair<Long, List<EpgEntry>>>()

    /** Fiches séries avec les saisons réunies de toutes les versions (VF, VOSTFR, VO…). */
    private val mergedInfoCache = ConcurrentHashMap<Int, SeriesInfo>()
    fun cachedSeriesInfo(id: Int) = mergedInfoCache[id] ?: seriesInfoCache[id]
    fun clearInfoCache() { movieInfoCache.clear(); seriesInfoCache.clear(); mergedInfoCache.clear() }

    /**
     * Fiche d'une série avec toutes les saisons trouvées dans ses autres versions : une version a les saisons
     * 1 à 10, une autre 5 à 15… Pour chaque épisode, la meilleure langue (VF, puis VOSTFR, puis VO).
     * Les versions dans d'autres langues (arabe, nordique…) ne servent que si rien d'autre n'a l'épisode.
     */
    suspend fun seriesInfoMerged(id: Int): SeriesInfo? {
        mergedInfoCache[id]?.let { return it }
        val main = seriesInfo(id) ?: return null
        val item = seriesItem(id) ?: return main
        val others = withContext(Dispatchers.Default) { versionsOf(item).filter { it.id != id }.take(6) }
        if (others.isEmpty()) return main
        val infos = coroutineScope { others.map { v -> async { v to seriesInfo(v.id) } }.map { it.await() } }
        val all = (listOf(item to main) + infos.mapNotNull { (v, i) -> i?.let { v to it } })
            .sortedByDescending { rankOf(it.first) } // tri stable : à langue égale, la version ouverte d'abord
        val best = LinkedHashMap<Pair<Int, Int>, Episode>()
        for ((v, inf) in all) for (e in inf.episodes) best.putIfAbsent(e.season to e.episodeNum, e.copy(lang = v.lang))
        val merged = main.copy(episodes = best.values.sortedWith(compareBy<Episode>({ it.season }, { it.episodeNum })))
        mergedInfoCache[id] = merged
        return merged
    }
    fun cachedMovieInfo(id: Int) = movieInfoCache[id]

    suspend fun movieInfo(id: Int): MovieInfo? = movieInfoCache[id] ?: withContext(Dispatchers.IO) {
        try {
            api?.vodInfo(id)?.let { i ->
                // Titre et résumé en français (TMDB) quand la clé est saisie dans Réglages
                val it0 = movie(id)
                val fr = Tmdb.fr(store.tmdbKey, true, i.tmdbId, it0?.title.orEmpty(), it0?.yearInt ?: 0)
                (if (fr == null) i else i.copy(frTitle = fr.title.takeIf { Tags.isLatin(it) }.orEmpty(), plot = fr.overview.ifBlank { i.plot }, genre = fr.genres.ifBlank { i.genre }, tmdbId = fr.id.takeIf { it > 0 } ?: i.tmdbId))
                    // Jamais de résumé ni de genres en arabe, grec, russe… (certaines fiches du fournisseur)
                    .let { x -> if (LangGuess.nonLatinShare(x.plot) > 0.3) x.copy(plot = "") else x }
                    .let { x -> if (LangGuess.nonLatinShare(x.genre) > 0.3) x.copy(genre = "") else x }
            }?.also { movieInfoCache[id] = it }
        } catch (e: Exception) { null }
    }

    suspend fun seriesInfo(id: Int): SeriesInfo? = seriesInfoCache[id] ?: withContext(Dispatchers.IO) {
        try {
            api?.seriesInfo(id)?.let { i ->
                val it0 = seriesItem(id)
                val fr = Tmdb.fr(store.tmdbKey, false, i.tmdbId, it0?.title.orEmpty(), it0?.yearInt ?: 0)
                (if (fr == null) i else i.copy(frTitle = fr.title.takeIf { Tags.isLatin(it) }.orEmpty(), plot = fr.overview.ifBlank { i.plot }, genre = fr.genres.ifBlank { i.genre },
                    tmdbId = fr.id.takeIf { it > 0 } ?: i.tmdbId))
                    // Jamais de résumé ni de genres en arabe, grec, russe… (certaines fiches du fournisseur)
                    .let { x -> if (LangGuess.nonLatinShare(x.plot) > 0.3) x.copy(plot = "") else x }
                    .let { x -> if (LangGuess.nonLatinShare(x.genre) > 0.3) x.copy(genre = "") else x }
            }?.also { seriesInfoCache[id] = it }
        } catch (e: Exception) { null }
    }

    /** Titres et résumés français des épisodes d'une saison (TMDB, si la clé est saisie). */
    suspend fun episodesFr(info: SeriesInfo, season: Int): Map<Int, Tmdb.Ep> = withContext(Dispatchers.IO) {
        Tmdb.season(store.tmdbKey, info.tmdbId, season) ?: emptyMap()
    }

    fun cachedEpg(streamId: Int): List<EpgEntry>? = epgCache[streamId]?.second

    /**
     * Recherche dans le programme TV : émissions en cours ou à venir (quelques heures, guide du fournisseur) sur les
     * chaînes françaises numérotées (TNT) et les principales chaînes françaises. En cours d'abord, puis par heure.
     * Les guides sont gardés 10 minutes : taper une autre recherche ne les redemande pas.
     */
    suspend fun searchTv(query: String, limit: Int = 30): List<Pair<LiveChannel, EpgEntry>> {
        val qs = SearchMatch.simplify(query)
        val words = SearchMatch.words(qs)
        if (SearchMatch.compact(qs).length < 3 || api == null) return emptyList()
        val chs = withContext(Dispatchers.Default) {
            ensureSort()
            val fr = frenchLiveCategories().map { it.id }.toSet()
            val hidden = store.hiddenCategories
            val cands = channels.filter { it.categoryId in fr && "live:${it.categoryId}" !in hidden }
            // Une seule version par chaîne (TF1 / TF1 HD…), TNT d'abord (1 à 26), puis les autres chaînes françaises
            val (tnt, rest) = dedupe(cands).partition { tntCache[it.id] != null }
            (tnt.sortedBy { tntCache[it.id] }.distinctBy { tntCache[it.id] } + rest).take(80)
        }
        val now = System.currentTimeMillis()
        val sem = kotlinx.coroutines.sync.Semaphore(8)
        val found = coroutineScope {
            chs.map { ch ->
                async {
                    sem.acquire()
                    val list = try { epg(ch.id) } finally { sem.release() }
                    list.filter { it.end > now && SearchMatch.matches(SearchMatch.compact(SearchMatch.simplify(it.title)), words) }
                        .map { ch to it }
                }
            }.flatMap { it.await() }
        }
        return found.sortedWith(compareBy<Pair<LiveChannel, EpgEntry>>({ it.second.start > now }, { it.second.start }, { tntCache[it.first.id] ?: Int.MAX_VALUE }))
            .take(limit)
    }

    /** « Sport du jour » : matchs et grands événements sportifs encore à venir aujourd'hui sur les chaînes sport françaises. */
    suspend fun sportToday(limit: Int = 25): List<Pair<LiveChannel, EpgEntry>> {
        if (api == null) return emptyList()
        val chs = withContext(Dispatchers.Default) {
            ensureSort()
            val fr = frenchLiveCategories().map { it.id }.toSet()
            val hidden = store.hiddenCategories
            dedupe(channels.filter { it.categoryId in fr && "live:${it.categoryId}" !in hidden && themeCache[it.id] == ChannelSort.Theme.SPORT }).take(40)
        }
        val now = System.currentTimeMillis()
        val midnight = java.util.Calendar.getInstance().apply {
            add(java.util.Calendar.DAY_OF_YEAR, 1); set(java.util.Calendar.HOUR_OF_DAY, 2); set(java.util.Calendar.MINUTE, 0)
        }.timeInMillis
        val sem = kotlinx.coroutines.sync.Semaphore(8)
        val found = coroutineScope {
            chs.map { ch ->
                async {
                    sem.acquire()
                    val list = try { epg(ch.id) } finally { sem.release() }
                    list.filter { it.end > now && it.start < midnight && com.faouzi.tv.util.SportTitle.isEvent(it.title) }.map { ch to it }
                }
            }.flatMap { it.await() }
        }
        return found.sortedBy { it.second.start }.distinctBy { SearchMatch.simplify(it.second.title) + it.second.start }.take(limit)
    }

    // ---------- Replay (chaînes dont le fournisseur garde les émissions passées) ----------

    /** Chaînes françaises avec replay, une ligne par chaîne (la version qui a le replay), dans l'ordre du Direct. */
    fun replayChannels(): List<LiveChannel> {
        val hidden = store.hiddenCategories
        val withArchive = channels.filter { it.archiveDays > 0 && "live:${it.categoryId}" !in hidden }
        if (withArchive.isEmpty()) return emptyList()
        ensureSort()
        val fr = frenchLiveCategories().map { it.id }.toSet()
        val byKey = LinkedHashMap<String, LiveChannel>()
        val order = frenchChannelsSorted().withIndex().associate { (variantKeyOf[it.value.id] ?: "id:${it.value.id}") to it.index }
        for (ch in withArchive) {
            if (ch.categoryId !in fr) continue
            val k = variantKeyOf[ch.id] ?: "id:${ch.id}"
            val prev = byKey[k]
            if (prev == null || ch.archiveDays > prev.archiveDays) byKey[k] = ch
        }
        return byKey.entries.sortedBy { order[it.key] ?: Int.MAX_VALUE }.map { it.value }
    }

    /** Genres du replay (TNT, Info, Sport, Cinéma…) qui ont au moins une chaîne avec replay. */
    fun replayGroups(list: List<LiveChannel>): List<Pair<String, List<LiveChannel>>> {
        val out = ArrayList<Pair<String, List<LiveChannel>>>()
        val tnt = list.filter { tntOf(it) != null }
        if (tnt.isNotEmpty()) out += ChannelSort.Theme.TNT.label to tnt
        for (t in ChannelSort.Theme.entries) {
            if (t == ChannelSort.Theme.TNT) continue
            val chs = list.filter { themeOf(it) == t }
            if (chs.isNotEmpty()) out += t.label to chs
        }
        return out
    }

    private val archiveCache = java.util.concurrent.ConcurrentHashMap<Int, Pair<Long, List<EpgEntry>>>()

    /** Émissions en replay d'une chaîne (gardées 10 minutes en mémoire). */
    suspend fun archive(ch: LiveChannel): List<EpgEntry> {
        val now = System.currentTimeMillis()
        archiveCache[ch.id]?.let { if (now - it.first < 10 * 60_000) return it.second }
        return withContext(Dispatchers.IO) {
            val list = try { api?.archiveEpg(ch.id) ?: emptyList() } catch (e: Exception) { emptyList() }
            val minStart = now - ch.archiveDays * 24L * 3600_000L
            list.filter { it.start >= minStart }.also { archiveCache[ch.id] = now to it }
        }
    }

    fun replayUrl(ch: LiveChannel, e: EpgEntry): String? = api?.replayUrl(ch.id, e)

    /** Réservé à l’affichage, distinct des contrôles anti-spoil. */
    suspend fun displayEpg(channel: LiveChannel): List<EpgEntry> {
        val direct = epg(channel.id)
        if (direct.isNotEmpty()) return direct
        val sourceId = channel.epgId?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        val alternatives = variantsOf(channel).asSequence()
            .filter { it.id != channel.id && it.epgId?.trim() == sourceId }
            .distinctBy { it.id }.take(2)
        for (alternate in alternatives) {
            val guide = epg(alternate.id)
            if (guide.isNotEmpty()) return guide
        }
        return emptyList()
    }

    suspend fun epg(streamId: Int): List<EpgEntry> {
        val c = epgCache[streamId]
        val now = System.currentTimeMillis()
        if (c != null && now - c.first < 10 * 60_000 && (c.second.isEmpty() || c.second.last().end > now)) return c.second
        return withContext(Dispatchers.IO) {
            val list = try { api?.shortEpg(streamId, 10) ?: emptyList() } catch (e: Exception) { emptyList() }
            val current = list.filter { it.end > now }
            epgCache[streamId] = now to current
            current
        }
    }

    companion object {
        val sessionSeed = System.currentTimeMillis().toInt()

        /** Version préférée d'un même titre : en français, puis la meilleure qualité, puis la plus récente. */
        /** Groupe « Enfants » du Direct. */
        const val KIDS_GROUP = "t:kids"

        /** Langues regardées par Faouzi : VF, puis VOSTFR, puis VO / multi ; les autres langues en dernier. */
        fun langRank(lang: String): Int = when (lang) {
            "FR" -> 5; "VOSTFR" -> 4; "MULTI" -> 3; "EN" -> 2; "" -> 1; else -> 0
        }

        fun preferredVersion(a: VodItem, b: VodItem, quebecA: Boolean = false, quebecB: Boolean = false): Boolean {
            // VF de France avant la VF québécoise
            val fa = langRank(a.lang) * 2 - (if (a.lang == "FR" && quebecA) 1 else 0)
            val fb = langRank(b.lang) * 2 - (if (b.lang == "FR" && quebecB) 1 else 0)
            if (fa != fb) return fa > fb
            val qa = Tags.quality(a.name); val qb = Tags.quality(b.name)
            if (qa != qb) return qa > qb
            return a.added > b.added
        }
    }
}
