package com.faouzi.tv.data

import kotlin.random.Random
import kotlinx.coroutines.asCoroutineDispatcher
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

enum class HomeScope { ALL, MOVIES, SERIES, KIDS, MANGA, DOCS }

enum class RowKind { POSTER, TOP10, CONTINUE, BROWSE, SAGA }

/** Ce qu'ouvre « Voir tout » : un genre, une sélection spéciale, ou une catégorie du fournisseur. */
data class Browse(val title: String, val scope: HomeScope, val genre: String? = null, val special: String? = null)

data class HomeRow(
    val id: String,
    val title: String,
    val items: List<VodItem>,
    val kind: RowKind = RowKind.POSTER,
    val progress: Map<String, Progress> = emptyMap(),
    val seeAll: Browse? = null,
)

data class HomeData(
    val banner: List<VodItem>,
    val rows: List<HomeRow>,
    /** « Parcourir par langue » : code langue → nombre de titres (calculé hors du fil principal). */
    val langs: List<Pair<String, Int>> = emptyList(),
)

/** Construit l'accueil façon Netflix à partir du catalogue (appelé hors du fil principal). */
class HomeBuilder(private val catalog: Catalog, private val store: UserStore) {

    /** Dessins animés par studio (réglé par l'application, lu dans les assets). */
    @Volatile var studios: Studios? = null

    /** Films et séries Marvel (réglé par l'application, lu dans les assets). */
    @Volatile var marvel: Marvel? = null

    /** Sagas lues comme une seule grande série (réglé par l'application, lu dans les assets). */
    @Volatile var sagas: Sagas? = null

    companion object {
        /** Rangées de genres, dans l'ordre d'affichage, avec le libellé façon Netflix. */
        val genreRows = listOf(
            "action" to "Action",
            "comedie" to "Comédies",
            "thriller" to "Thrillers",
            "horreur" to "Horreur",
            "scifi" to "Science-fiction et fantastique",
            "drame" to "Drames",
            "crime" to "Policiers",
            "romance" to "Romance",
            "aventure" to "Aventure",
            "animation" to "Animation",
            "famille" to "En famille",
            "docu" to "Documentaires",
            "guerre" to "Guerre et histoire",
            "biopic" to "Inspirés de faits réels",
            "western" to "Westerns",
            "musique" to "Musique",
            "sport" to "Sport",
        )
        val genreLabel = genreRows.toMap()
        private val kidsGenres = setOf("animation", "famille")
        /** Catégories de mangas / animes japonais du fournisseur. */
        val mangaCat = Regex("(?iu)(^|[^\\p{L}])(mangas?|animes?|anim[ée]s? japonais|animation japonaise|japanimation|crunchyroll|adn|otaku|shonen|shōnen)([^\\p{L}]|$)")

        fun matchesGenre(item: VodItem, genre: String): Boolean =
            if (genre == "scifi") item.genreIds.contains("scifi") || item.genreIds.contains("fantastique") else item.genreIds.contains(genre)

        fun typesOf(scope: HomeScope) = when (scope) {
            HomeScope.MOVIES -> listOf(ContentType.MOVIE)
            HomeScope.SERIES -> listOf(ContentType.SERIES)
            else -> listOf(ContentType.MOVIE, ContentType.SERIES)
        }
    }

    private fun allOf(scope: HomeScope): List<VodItem> = typesOf(scope).flatMap { catalog.vodItems(it) }

    /**
     * Titres mis en avant : langues choisies, catégories non masquées, titres en alphabet latin (français / anglais),
     * avec une affiche, sans doublons (même titre dans plusieurs catégories).
     */
    fun pool(scope: HomeScope): List<VodItem> {
        // Même état du catalogue / des réglages : on réutilise (« Voir tout » n'a plus à tout reparcourir)
        val st = stamp()
        poolCache[scope]?.let { if (it.first == st) return it.second }
        val langs = store.effectiveLanguages()
        val hidden = store.hiddenCategories
        val result = ArrayList<VodItem>()
        for (type in typesOf(scope)) {
            // Catégories masquées / langue : décidé une fois par catégorie, pas pour chaque titre
            val okCat = HashMap<String, Boolean>()
            val seen = HashMap<String, VodItem>()
            val mangaCatOk = HashMap<String, Boolean>()
            val docCatOk = HashMap<String, Boolean>()
            for (it in catalog.vodItems(type)) {
                if (it.image == null) continue
                if (!okCat.getOrPut(it.categoryId) { langs.contains(it.lang) && !hidden.contains("${type.key}:${it.categoryId}") }) continue
                if (scope == HomeScope.DOCS) {
                    // Documentaires : genre « Documentaire » ou catégorie « Docu… » du fournisseur
                    val ok = docCatOk.getOrPut(it.categoryId) { catalog.categoryOf(it)?.name?.let { n -> DocThemes.category.containsMatchIn(n) } == true }
                    if (!ok && "docu" !in it.genreIds) continue
                    if (!it.latin) continue
                } else if (scope == HomeScope.MANGA) {
                    // Mangas / animes : catégorie « Manga », « Anime »… ou dessin animé asiatique
                    val ok = mangaCatOk.getOrPut(it.categoryId) { catalog.categoryOf(it)?.name?.let { n -> mangaCat.containsMatchIn(n) } == true }
                    if (!ok && !(it.asian && "animation" in it.genreIds)) continue
                } else {
                    if (!it.latin) continue
                    val studio = if (scope == HomeScope.KIDS) studioOf(it) else null
                    // Asiatique : seulement s'il est dans un Top France (ou un Ghibli dans l'onglet Enfants)
                    if (it.asian && !TopCharts.charted(it) && studio?.id != "ghibli") continue
                    if (scope == HomeScope.KIDS && studio == null && it.genreIds.none { g -> g in kidsGenres }) continue
                }
                val prev = seen[it.norm]
                if (prev == null || better(it, prev)) seen[it.norm] = it
            }
            result.addAll(seen.values)
        }
        // Trié une fois du plus récent au plus ancien : les rangées n'ont plus qu'à filtrer
        result.sortByDescending { it.added }
        poolCache[scope] = st to result
        return result
    }

    private val poolCache = java.util.concurrent.ConcurrentHashMap<HomeScope, Pair<String, List<VodItem>>>()

    /** Studio d'un dessin animé (Disney, Pixar…), ou null. */
    fun studioOf(it: VodItem): Studios.Studio? =
        if (it.type != ContentType.MOVIE) null
        else studios?.studioOf(it.title, it.yearInt, it.genreIds.any { g -> g in kidsGenres })

    /** État qui change le contenu de l'accueil : catalogue, tes goûts / réglages, Top 10. */
    fun stamp(): String = "${catalog.version}/${store.revision}/${TopCharts.version}"

    /** Prépare Accueil, Films et Séries en arrière-plan (fil de basse priorité : la TV ne saccade pas). */
    suspend fun prewarm() = kotlinx.coroutines.withContext(lowPriority) {
        val st = stamp()
        for (sc in listOf(HomeScope.ALL, HomeScope.MOVIES, HomeScope.SERIES)) {
            try { build(sc, st) } catch (_: Exception) { }
        }
    }

    private val lowPriority = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "home-prewarm").apply { priority = Thread.MIN_PRIORITY; isDaemon = true }
    }.asCoroutineDispatcher()

    private fun better(a: VodItem, b: VodItem) = Catalog.preferredVersion(a, b)

    private fun score(item: VodItem, prefGenres: Set<String>): Double {
        var s = 0.0
        item.genreIds.forEach { g ->
            if (prefGenres.contains(g)) s += 3.0
            s += store.genreLike(g).coerceAtMost(10) * 1.0
        }
        s += store.catLike("${item.type.key}:${item.categoryId}").coerceAtMost(10) * 1.5
        s += item.rating / 2.0
        return s
    }

    private fun watched(it: VodItem) = store.isFinished(it.key) || store.progressOf(it.key) != null

    /** Dernier accueil calculé par onglet, avec l'état du catalogue / des goûts / du Top 10 qui l'a produit. */
    private val cache = java.util.concurrent.ConcurrentHashMap<HomeScope, Pair<String, HomeData>>()

    /** Dernier accueil connu pour cet onglet (même s'il date un peu) : affiché tout de suite en entrant dans l'onglet. */
    fun cached(scope: HomeScope): HomeData? = cache[scope]?.second

    /** Dossier où l'accueil est enregistré (réglé par l'application). */
    @Volatile var diskDir: java.io.File? = null

    /** Change quand l'accueil enregistré a été relu : l'écran l'affiche sans attendre le catalogue. */
    var diskVersion by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    /** Relit l'accueil enregistré (au démarrage, avant le gros catalogue). */
    fun loadDisk() {
        val dir = diskDir ?: return
        var any = false
        for (sc in listOf(HomeScope.ALL, HomeScope.MOVIES, HomeScope.SERIES)) {
            if (cache[sc] != null) continue
            HomeDisk.load(dir, sc, store)?.let { cache.putIfAbsent(sc, "disk" to it); any = true }
        }
        if (any) diskVersion++
    }

    /** Accueil à jour : recalculé seulement si le catalogue, tes goûts ou le Top 10 ont changé depuis la dernière fois. */
    fun build(scope: HomeScope, stamp: String): HomeData {
        cache[scope]?.let { if (it.first == stamp) return it.second }
        val d = buildFresh(scope)
        cache[scope] = stamp to d
        if (scope != HomeScope.KIDS && scope != HomeScope.MANGA && scope != HomeScope.DOCS) diskDir?.let { HomeDisk.save(it, scope, d) }
        return d
    }

    private fun buildFresh(scope: HomeScope): HomeData {
        if (scope == HomeScope.KIDS) return buildKids()
        if (scope == HomeScope.MANGA) return buildManga()
        if (scope == HomeScope.DOCS) return buildDocs()
        val pool = pool(scope)
        val prefGenres = store.genres
        val rows = ArrayList<HomeRow>()
        val now = System.currentTimeMillis() / 1000
        val types = typesOf(scope)
        val seed = Catalog.sessionSeed + scope.ordinal

        // 1. Continuer à regarder
        val cont = types.flatMap { store.continueWatching(it) }.sortedByDescending { it.updatedAt }
            .mapNotNull { p -> (catalog.itemByKey(p.key) as? VodItem)?.let { it to p } }
            .filter { scope != HomeScope.KIDS || it.first.genreIds.any { g -> g in kidsGenres } }
            // Un même titre commencé en VO puis en VF : une seule fois (la plus récente)
            .distinctBy { it.first.norm.ifEmpty { it.first.key } }
        if (cont.isNotEmpty()) rows += HomeRow("cont", "Continuer à regarder pour ${store.profileName}   ·   ≡ ou 🔴 pour retirer", cont.map { it.first }, RowKind.CONTINUE, cont.associate { it.first.key to it.second })

        // 1 bis. Nouveaux épisodes (séries de Ma liste ou en cours, mises à jour depuis ta dernière visite)
        if (scope == HomeScope.ALL || scope == HomeScope.SERIES) {
            val keys = (store.favoriteKeys("series") + store.continueWatching(ContentType.SERIES).map { it.key }).distinct()
            val fresh = keys.mapNotNull { catalog.itemByKey(it) as? VodItem }.filter { store.hasNewEpisode(it) }
            if (fresh.isNotEmpty()) rows += HomeRow("newep", "Nouveaux épisodes", fresh)
        }

        // 2. Ma liste
        val favs = types.flatMap { t -> store.favoriteKeys(t.key) }.mapNotNull { catalog.itemByKey(it) as? VodItem }
        if (favs.isNotEmpty()) rows += HomeRow("mylist", "Ma liste   ·   ≡ ou 🔴 pour retirer", favs, seeAll = Browse("Ma liste", scope, special = "mylist"))

        // 3. Top 10 : tendances de la semaine (TMDB) présentes dans ton catalogue ;
        //    à défaut (pas configuré, trop peu de titres trouvés), calcul maison : récent + bien noté
        val charted = TopCharts.match(pool, movies = ContentType.MOVIE in types, series = ContentType.SERIES in types)
        val fromCharts = charted.size >= 5
        val top10 = if (fromCharts) charted else {
            val recentPool = pool.filter { it.added > now - 60L * 86400 }.ifEmpty { pool }
            recentPool.sortedByDescending { it.rating * 2 + (it.added - now) / 86400.0 / 15.0 }.take(10)
        }
        if (top10.size >= 5) rows += HomeRow("top10", when {
            fromCharts && scope == HomeScope.MOVIES -> "Top 10 des films cette semaine"
            fromCharts && scope == HomeScope.SERIES -> "Top 10 des séries cette semaine"
            fromCharts -> "Top 10 cette semaine"
            scope == HomeScope.MOVIES -> "Top 10 des films aujourd'hui"
            scope == HomeScope.SERIES -> "Top 10 des séries aujourd'hui"
            else -> "Top 10 aujourd'hui"
        }, top10, RowKind.TOP10)

        // 4. Nouveautés
        val news = pool.take(30) // pool déjà trié du plus récent au plus ancien
        rows += HomeRow("new", "Nouveautés", news, seeAll = Browse("Nouveautés", scope, special = "new"))

        // 4 bis. Marvel : tous les films et séries Marvel du catalogue (du plus récent au plus ancien)
        val marvelItems = marvelOf(scope)
        if (marvelItems.size >= 3) rows += HomeRow("marvel", "Marvel", marvelItems.take(40), seeAll = Browse("Marvel", scope, special = "marvel"))

        // 5. Pour toi
        if (store.hasTasteSignal()) {
            val rnd = Random(seed)
            val forYou = pool.asSequence().filter { !watched(it) && !store.isFavorite(it.key) }
                .map { it to score(it, prefGenres) + rnd.nextDouble() * 2.0 }
                .filter { it.second > 3.0 }.sortedByDescending { it.second }.take(30).map { it.first }.toList()
            if (forYou.isNotEmpty()) rows += HomeRow("foryou", "Pour toi", forYou)
        }

        // 6. Parce que tu as regardé…
        val last = cont.firstOrNull()?.first
        if (last != null && last.genreIds.isNotEmpty()) {
            val similar = similar(last, pool, 25)
            if (similar.size >= 5) rows += HomeRow("because", "Parce que tu as regardé ${last.title}", similar)
        }

        // 7. Genres (les plus récents d'abord), genres préférés en premier
        val genres = genreRows.sortedByDescending { (g, _) -> if (prefGenres.contains(g)) 1 else 0 }
        for ((g, label) in genres) {
            if (g == "fantastique") continue
            val items = pool.filter { matchesGenre(it, g) } // déjà du plus récent au plus ancien
            if (items.size >= 4) rows += HomeRow("g:$g", label, items.take(30), seeAll = Browse(label, scope, genre = g))
        }

        // 8. Les mieux notés
        val best = pool.filter { it.rating >= 7.0 }.sortedByDescending { it.rating }.take(30)
        if (best.size >= 5) rows += HomeRow("best", "Les mieux notés", best, seeAll = Browse("Les mieux notés", scope, special = "best"))

        // 9. Décennies
        for ((from, label) in listOf(1980 to "Années 80", 1990 to "Années 90", 2000 to "Années 2000")) {
            val items = pool.filter { it.yearInt in from until from + 10 }.sortedByDescending { it.rating }
            if (items.size >= 5) rows += HomeRow("d:$from", label, items.take(30), seeAll = Browse(label, scope, special = "decade:$from"))
        }

        // 10. Catalogue du fournisseur (toutes langues) : tout reste accessible
        if (scope != HomeScope.KIDS) rows += HomeRow("browse", "Parcourir par langue", emptyList(), RowKind.BROWSE)

        // Bannière : 5 titres récents (30 j) bien notés, selon tes goûts ; change à chaque lancement
        val recent = pool.filter { it.added > now - 30L * 86400 }
        val bannerBase = (if (recent.size >= 5) recent else pool)
            .map { it to score(it, prefGenres) + it.rating }.sortedByDescending { it.second }.take(25).map { it.first }
        val banner = bannerBase.shuffled(Random(seed + 10)).take(5)
        val langs = if (scope == HomeScope.KIDS || scope == HomeScope.MANGA) emptyList() else
            allOf(scope).groupingBy { it.lang }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }
        return HomeData(banner, rows, langs)
    }

    /**
     * Titres Marvel de l'onglet, du plus récent au plus ancien. Viennent de [pool] : une seule version par titre
     * (la meilleure, en français d'abord), avec affiche, dans tes langues, hors catégories masquées.
     */
    fun marvelOf(scope: HomeScope): List<VodItem> {
        val m = marvel ?: return emptyList()
        val catName = HashMap<String, String?>()
        return pool(scope).filter {
            if (it.name.isBlank() || it.id <= 0) return@filter false
            val cat = catName.getOrPut("${it.type.key}:${it.categoryId}") { catalog.categoryOf(it)?.name }
            m.isMarvel(it.title, it.yearInt, it.type == ContentType.SERIES, cat)
        }.sortedWith(compareByDescending<VodItem> { it.yearInt }.thenByDescending { it.added })
    }

    /**
     * Parties de chaque saga trouvées dans le catalogue (une version par partie, la meilleure : française d'abord),
     * dans tes langues et hors catégories masquées. Recalculé seulement si le catalogue ou les réglages changent.
     */
    private fun sagaIndex(): Map<String, List<VodItem>> {
        val all = sagas ?: return emptyMap()
        val st = stamp()
        sagaCache?.let { if (it.first == st) return it.second }
        val langs = store.effectiveLanguages()
        val hidden = store.hiddenCategories
        val found = HashMap<String, Array<VodItem?>>()
        for (type in listOf(ContentType.MOVIE, ContentType.SERIES)) {
            val okCat = HashMap<String, Boolean>()
            for (it in catalog.vodItems(type)) {
                if (it.name.isBlank() || it.id <= 0) continue
                if (!okCat.getOrPut(it.categoryId) { langs.contains(it.lang) && !hidden.contains("${type.key}:${it.categoryId}") }) continue
                val (saga, idx) = all.find(type, it.title, it.yearInt) ?: continue
                val arr = found.getOrPut(saga.id) { arrayOfNulls(saga.parts.size) }
                val prev = arr[idx]
                if (prev == null || better(it, prev)) arr[idx] = it
            }
        }
        val result = found.mapValues { (_, arr) -> arr.filterNotNull() }
        sagaCache = st to result
        return result
    }

    @Volatile private var sagaCache: Pair<String, Map<String, List<VodItem>>>? = null

    /** Parties (séries, films) d'une saga présentes dans le catalogue, dans l'ordre de l'histoire. */
    fun sagaParts(id: String): List<VodItem> = sagaIndex()[id] ?: emptyList()

    /** Partie qui suit [item] dans sa saga (pour enchaîner la lecture), ou null. */
    fun sagaNext(item: VodItem): VodItem? {
        val all = sagas ?: return null
        val (saga, idx) = all.find(item.type, item.title, item.yearInt) ?: return null
        val parts = sagaIndex()[saga.id] ?: return null
        val pos = parts.indexOfFirst { p -> all.find(p.type, p.title, p.yearInt)?.second == idx }
        return if (pos >= 0) parts.getOrNull(pos + 1) else null
    }

    /** Une rangée par saga de l'onglet : au moins deux parties trouvées (sinon c'est une série comme une autre). */
    private fun sagaRows(tab: String): List<HomeRow> {
        val all = sagas ?: return emptyList()
        val idx = sagaIndex()
        return all.sagas.filter { it.tab == tab }.mapNotNull { s ->
            val parts = idx[s.id] ?: return@mapNotNull null
            if (parts.size < 2) null else HomeRow("saga:${s.id}", s.label, parts, RowKind.SAGA)
        }
    }

    /** Reprises (« Continuer à regarder ») limitées aux titres de cet onglet. */
    private fun continueRow(pool: List<VodItem>): HomeRow? {
        val keys = pool.mapTo(HashSet()) { it.key }
        val cont = listOf(ContentType.MOVIE, ContentType.SERIES).flatMap { store.continueWatching(it) }.sortedByDescending { it.updatedAt }
            .filter { it.key in keys }
            .mapNotNull { p -> (catalog.itemByKey(p.key) as? VodItem)?.let { it to p } }
            .distinctBy { it.first.norm.ifEmpty { it.first.key } }
        if (cont.isEmpty()) return null
        return HomeRow("cont", "Continuer à regarder   ·   ≡ ou 🔴 pour retirer", cont.map { it.first }, RowKind.CONTINUE, cont.associate { it.first.key to it.second })
    }

    private fun bannerOf(items: List<VodItem>): List<VodItem> =
        items.filter { it.backdrop != null || it.image != null }.sortedByDescending { it.rating }.take(20)
            .shuffled(Random(Catalog.sessionSeed + 77)).take(5)

    /** Onglet Enfants : dessins animés par studio (Disney, Pixar, DreamWorks…), puis les autres et les séries animées. */
    private fun buildKids(): HomeData {
        val pool = pool(HomeScope.KIDS)
        val rows = ArrayList<HomeRow>()
        continueRow(pool)?.let { rows += it }
        rows += sagaRows("kids")
        val byStudio = LinkedHashMap<String, MutableList<VodItem>>()
        val studioList = studios?.studios ?: emptyList()
        val matched = HashSet<String>()
        for (it in pool) {
            val st = studioOf(it) ?: continue
            byStudio.getOrPut(st.id) { ArrayList() }.add(it)
            matched += it.key
        }
        for (st in studioList) {
            val items = byStudio[st.id] ?: continue
            if (items.isEmpty()) continue
            // Du plus récent au plus ancien (année du film)
            val sorted = items.sortedByDescending { it.yearInt }
            rows += HomeRow("s:${st.id}", st.label, sorted.take(40), seeAll = Browse(st.label, HomeScope.KIDS, special = "studio:${st.id}"))
        }
        val cartoons = pool.filter { it.type == ContentType.MOVIE && it.key !in matched && "animation" in it.genreIds }
        if (cartoons.isNotEmpty()) rows += HomeRow("k:films", "Autres dessins animés", cartoons.take(40), seeAll = Browse("Autres dessins animés", HomeScope.KIDS, special = "kids:films"))
        val series = pool.filter { it.type == ContentType.SERIES && "animation" in it.genreIds }
        if (series.isNotEmpty()) rows += HomeRow("k:series", "Séries animées", series.take(40), seeAll = Browse("Séries animées", HomeScope.KIDS, special = "kids:series"))
        val family = pool.filter { it.key !in matched && "animation" !in it.genreIds }
        if (family.isNotEmpty()) rows += HomeRow("k:famille", "En famille", family.take(40), seeAll = Browse("En famille", HomeScope.KIDS, special = "kids:famille"))
        val studioItems = pool.filter { it.key in matched }
        return HomeData(bannerOf(studioItems.ifEmpty { pool }), rows)
    }

    /** Onglet Mangas : films et séries animes, puis une rangée par catégorie manga du fournisseur. */
    private fun buildManga(): HomeData {
        val pool = pool(HomeScope.MANGA)
        val rows = ArrayList<HomeRow>()
        continueRow(pool)?.let { rows += it }
        rows += sagaRows("manga")
        val series = pool.filter { it.type == ContentType.SERIES }
        if (series.isNotEmpty()) rows += HomeRow("m:series", "Séries mangas", series.take(40), seeAll = Browse("Séries mangas", HomeScope.MANGA, special = "manga:series"))
        val films = pool.filter { it.type == ContentType.MOVIE }
        if (films.isNotEmpty()) rows += HomeRow("m:films", "Films mangas", films.take(40), seeAll = Browse("Films mangas", HomeScope.MANGA, special = "manga:films"))
        val ghibli = pool.filter { studios?.studioOf(it.title, it.yearInt, true)?.id == "ghibli" && it.type == ContentType.MOVIE }
        if (ghibli.isNotEmpty()) rows += HomeRow("m:ghibli", "Studio Ghibli", ghibli.sortedByDescending { it.yearInt })
        // Catégories du fournisseur (« Manga VF », « Anime VOSTFR »…)
        val byCat = pool.groupBy { "${it.type.key}:${it.categoryId}" }
        for ((k, items) in byCat.entries.sortedByDescending { it.value.size }) {
            if (items.size < 4) continue
            val first = items.first()
            val name = catalog.categoryOf(first)?.cleanName ?: continue
            rows += HomeRow("m:c:$k", name, items.take(40), seeAll = Browse(name, HomeScope.MANGA, special = "cat:$k"))
        }
        return HomeData(bannerOf(pool), rows)
    }

    /** Onglet Documentaires : doc du jour, puis une rangée par thème (Algérie & Maghreb, Histoire, Nature…). */
    private fun buildDocs(): HomeData {
        val pool = pool(HomeScope.DOCS)
        val rows = ArrayList<HomeRow>()
        continueRow(pool)?.let { rows += it }
        DocThemes.ofTheDay(pool)?.let { rows += HomeRow("doc:jour", "📌 Le doc du jour", listOf(it)) }
        for (t in DocThemes.themes) {
            val items = pool.filter { DocThemes.matches(t, it) }
            if (items.size >= 3) rows += HomeRow("doc:${t.id}", t.label, items.take(40), seeAll = Browse(t.label, HomeScope.DOCS, special = "docs:${t.id}"))
        }
        val series = pool.filter { it.type == ContentType.SERIES }
        if (series.isNotEmpty()) rows += HomeRow("doc:series", "Séries documentaires", series.take(40), seeAll = Browse("Séries documentaires", HomeScope.DOCS, special = "docs:series"))
        val best = pool.filter { it.rating >= 7.0 }.sortedByDescending { it.rating }
        if (best.size >= 5) rows += HomeRow("doc:best", "Les mieux notés", best.take(40), seeAll = Browse("Documentaires les mieux notés", HomeScope.DOCS, special = "best"))
        if (pool.isNotEmpty()) rows += HomeRow("doc:all", "Tous les documentaires", pool.take(40), seeAll = Browse("Tous les documentaires", HomeScope.DOCS, special = "new"))
        return HomeData(bannerOf(pool), rows)
    }

    fun similar(item: VodItem, pool: List<VodItem> = pool(if (item.type == ContentType.MOVIE) HomeScope.MOVIES else HomeScope.SERIES), limit: Int = 20): List<VodItem> =
        pool.asSequence().filter { it.norm != item.norm && it.genreIds.any { g -> g in item.genreIds } }
            .map { it to it.genreIds.count { g -> g in item.genreIds } * 3.0 + it.rating / 2 }
            .sortedByDescending { it.second }.take(limit).map { it.first }.toList()

    /** Contenu d'un « Voir tout ». */
    fun browse(b: Browse, sort: String): List<VodItem> {
        val items: List<VodItem> = when {
            b.special == "mylist" -> typesOf(b.scope).flatMap { t -> store.favoriteKeys(t.key) }.mapNotNull { catalog.itemByKey(it) as? VodItem }
            b.special == "new" -> pool(b.scope)
            b.special == "best" -> pool(b.scope).filter { it.rating >= 7.0 }
            b.special?.startsWith("decade:") == true -> {
                val from = b.special.substringAfter(':').toInt()
                pool(b.scope).filter { it.yearInt in from until from + 10 }
            }
            b.special?.startsWith("lang:") == true -> {
                val code = b.special.substringAfter(':')
                typesOf(b.scope).flatMap { catalog.vodItems(it) }.filter { it.lang == code && !store.hiddenCategories.contains("${it.type.key}:${it.categoryId}") }
            }
            b.special?.startsWith("actor:") == true -> {
                val credits = Tmdb.personCredits(store.tmdbKey, b.special.substringAfter(':')) ?: emptyList()
                // Une seule version par titre, la française d'abord, hors catégories masquées
                val all = typesOf(b.scope).asSequence().flatMap { catalog.vodItems(it).asSequence() }
                    .filter { !store.hiddenCategories.contains("${it.type.key}:${it.categoryId}") }
                    .sortedByDescending { it.lang == "FR" }
                return com.faouzi.tv.util.Credits.match(credits, all, { it.title }, { it.yearInt })
                    .let { if (sort == "recent") it else catalog.sortItems(it, sort) }
            }
            b.special?.startsWith("studio:") == true -> {
                val id = b.special.substringAfter(':')
                pool(HomeScope.KIDS).filter { studioOf(it)?.id == id }.sortedByDescending { it.yearInt }
            }
            b.special == "marvel" -> marvelOf(b.scope)
            b.special == "kids:films" -> pool(HomeScope.KIDS).filter { it.type == ContentType.MOVIE && studioOf(it) == null && "animation" in it.genreIds }
            b.special == "kids:series" -> pool(HomeScope.KIDS).filter { it.type == ContentType.SERIES && "animation" in it.genreIds }
            b.special == "kids:famille" -> pool(HomeScope.KIDS).filter { studioOf(it) == null && "animation" !in it.genreIds }
            b.special == "docs:series" -> pool(HomeScope.DOCS).filter { it.type == ContentType.SERIES }
            b.special?.startsWith("docs:") == true -> {
                val t = DocThemes.themes.firstOrNull { it.id == b.special.substringAfter(':') }
                if (t == null) emptyList() else pool(HomeScope.DOCS).filter { DocThemes.matches(t, it) }
            }
            b.special == "manga:films" -> pool(HomeScope.MANGA).filter { it.type == ContentType.MOVIE }
            b.special == "manga:series" -> pool(HomeScope.MANGA).filter { it.type == ContentType.SERIES }
            b.special?.startsWith("cat:") == true -> {
                val k = b.special.substringAfter(':')
                pool(b.scope).filter { "${it.type.key}:${it.categoryId}" == k }
            }
            b.genre != null -> pool(b.scope).filter { matchesGenre(it, b.genre) }
            else -> pool(b.scope)
        }
        if (b.special == "mylist" && sort == "recent") return items
        return catalog.sortItems(items, sort)
    }
}
