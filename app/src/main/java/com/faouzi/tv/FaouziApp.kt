package com.faouzi.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.faouzi.tv.data.Catalog
import com.faouzi.tv.data.UserStore
import com.faouzi.tv.data.XtreamApi
import com.faouzi.tv.player.LivePlayback

class FaouziApp : Application(), ImageLoaderFactory {

    lateinit var store: UserStore
    lateinit var catalog: Catalog
    lateinit var live: LivePlayback
    /** Créé sur le fil principal au démarrage : son état Compose (diskVersion) créé depuis un fil de fond faisait
     *  planter l'écran d'accueil (« Reading a state that was created after the snapshot was taken »). */
    lateinit var home: com.faouzi.tv.data.HomeBuilder

    /** Tâches de fond qui survivent aux changements d'écran. */
    val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Dernier Top 10 enregistré (petit fichier), pour que l'accueil l'affiche dès l'ouverture
        try { com.faouzi.tv.data.TopCharts.load(filesDir) } catch (_: Exception) { }
        // Journal de plantage : affiché au lancement suivant pour pouvoir le signaler
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                crashFile.writeText(scrub("FaouziTV ${BuildConfig.VERSION_NAME}\n" + android.util.Log.getStackTraceString(e)))
            } catch (_: Exception) { }
            previous?.uncaughtException(t, e)
        }
        store = UserStore(this)
        // L'app s'est arrêtée pendant le dernier démarrage sur la dernière chaîne (plantage, même natif) :
        // on garde la fin du journal pour pouvoir le signaler, et on n'ouvre pas la chaîne cette fois-ci
        liveBootFailed = store.liveBootPending
        if (liveBootFailed) {
            store.liveBootPending = false
            saveCrashLog()
        }
        catalog = Catalog(this, store)
        catalog.setCredentials(store.credentials)
        home = com.faouzi.tv.data.HomeBuilder(catalog, store).also { it.diskDir = java.io.File(filesDir, "home"); it.studios = studios; it.marvel = marvel; it.sagas = sagas }
        live = LivePlayback(this, store, catalog)
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(XtreamApi.http)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.10).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(250L * 1024 * 1024).build() }
        .crossfade(false)
        .allowRgb565(true)
        .respectCacheHeaders(false)
        .build()

    /** Retire serveur, identifiant et mot de passe (le rapport peut finir sur le GitHub public). */
    fun scrub(text: String): String {
        val c = try { store.credentials } catch (_: Exception) { null }
        return com.faouzi.tv.util.Privacy.scrub(text, c?.server, c?.user, c?.pass)
    }

    val crashFile get() = java.io.File(filesDir, "crash.txt")

    /** Le démarrage précédent sur la dernière chaîne n'a pas abouti (voir [UserStore.liveBootPending]). */
    var liveBootFailed = false

    /** Film / série choisi depuis la rangée « À suivre » de Google TV, à ouvrir dès que le catalogue est prêt. */
    @Volatile var pendingOpen: String? = null

    /**
     * Récupère dans le journal Android la trace du plantage précédent (une app peut lire ses propres lignes),
     * y compris un plantage natif (FFmpeg, décodeur) que le gestionnaire Java ne voit pas.
     */
    private fun saveCrashLog() {
        if (crashFile.exists()) return // trace Java déjà enregistrée
        try {
            val p = ProcessBuilder("logcat", "-d", "-v", "time", "-t", "4000").redirectErrorStream(true).start()
            val lines = p.inputStream.bufferedReader().use { it.readLines() }
            p.waitFor()
            val i = lines.indexOfLast { l -> CRASH_MARKERS.any { l.contains(it) } }
            if (i < 0) return
            val excerpt = lines.subList((i - 3).coerceAtLeast(0), (i + 45).coerceAtMost(lines.size))
            crashFile.writeText(scrub("FaouziTV ${BuildConfig.VERSION_NAME} — arrêt au démarrage du Direct\n" + excerpt.joinToString("\n")))
        } catch (_: Exception) { }
    }

    /** Dessins animés par studio (onglet Enfants), lus une fois dans les assets. */
    val sagas: com.faouzi.tv.data.Sagas by lazy {
        com.faouzi.tv.data.Sagas(try { assets.open("sagas.txt").bufferedReader().use { it.readText() } } catch (_: Exception) { "" })
    }
    val marvel: com.faouzi.tv.data.Marvel by lazy {
        com.faouzi.tv.data.Marvel(try { assets.open("marvel.txt").bufferedReader().use { it.readText() } } catch (_: Exception) { "" })
    }
    val studios: com.faouzi.tv.data.Studios by lazy {
        com.faouzi.tv.data.Studios(try { assets.open("studios.txt").bufferedReader().use { it.readText() } } catch (_: Exception) { "" })
    }

    companion object {
        private val CRASH_MARKERS = listOf("FATAL EXCEPTION", "Fatal signal", "Abort message", "JNI DETECTED ERROR")
        lateinit var instance: FaouziApp
            private set
    }
}
