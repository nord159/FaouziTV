package com.faouzi.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.faouzi.tv.data.Catalog
import com.faouzi.tv.data.HomeBuilder
import com.faouzi.tv.data.Studios
import com.faouzi.tv.data.UserStore
import com.faouzi.tv.data.XtreamApi
import com.faouzi.tv.phone.FireRemote

/**
 * Application de la version téléphone. Même nom que celle de l'app TV : le code partagé (data/) l'utilise
 * ([instance] pour le contexte, les assets et les préférences).
 */
class FaouziApp : Application(), ImageLoaderFactory {

    lateinit var store: UserStore
    lateinit var catalog: Catalog
    lateinit var home: HomeBuilder
    lateinit var remote: FireRemote
    /** Chaîne regardée en ce moment (le code partagé des Fennecs s'en sert pour ne pas gâcher le match regardé). */
    val live = LiveNow()

    class LiveNow { @Volatile var current: com.faouzi.tv.data.LiveChannel? = null }

    val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

    val studios: Studios by lazy {
        Studios(try { assets.open("studios.txt").bufferedReader().use { it.readText() } } catch (_: Exception) { "" })
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        try { com.faouzi.tv.data.TopCharts.load(filesDir) } catch (_: Exception) { }
        store = UserStore(this)
        catalog = Catalog(this, store)
        catalog.setCredentials(store.credentials)
        home = HomeBuilder(catalog, store).also { it.diskDir = java.io.File(filesDir, "home"); it.studios = studios }
        remote = FireRemote(this)
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(XtreamApi.http)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.15).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(250L * 1024 * 1024).build() }
        .crossfade(true)
        .respectCacheHeaders(false)
        .build()

    companion object {
        lateinit var instance: FaouziApp
            private set
    }
}
