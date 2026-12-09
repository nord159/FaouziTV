package com.faouzi.tv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** Test de connexion : on lit une chaîne du fournisseur pendant quelques secondes et on mesure le débit. */
object SpeedTest {
    class Result(val mbps: Double, val firstByteMs: Long, val channel: String)

    /** Débit conseillé par qualité (Mbit/s), pour expliquer le résultat simplement. */
    fun verdict(mbps: Double): String = when {
        mbps >= 25 -> "Excellent : tout passe, même la 4K"
        mbps >= 12 -> "Très bon : Full HD sans souci"
        mbps >= 6 -> "Correct : HD OK, la 4K peut couper"
        mbps >= 3 -> "Juste : préfère les chaînes SD / HD"
        else -> "Faible : ça va couper. Rapproche la box ou branche un câble réseau"
    }

    suspend fun run(catalog: Catalog, store: UserStore, seconds: Int = 8): Result? = withContext(Dispatchers.IO) {
        val api = catalog.api ?: return@withContext null
        val ch = catalog.channels.firstOrNull { it.id == store.lastLiveChannel } ?: catalog.channels.firstOrNull() ?: return@withContext null
        val start = System.currentTimeMillis()
        try {
            XtreamApi.http.newCall(Request.Builder().url(api.liveUrl(ch.id, "ts")).build()).execute().use { r ->
                if (!r.isSuccessful) return@withContext null
                val input = r.body?.byteStream() ?: return@withContext null
                val buf = ByteArray(64 * 1024)
                var first = -1L
                var bytes = 0L
                var t0 = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    val now = System.currentTimeMillis()
                    if (first < 0) { first = now - start; t0 = now } else bytes += n
                    if (now - t0 > seconds * 1000L) break
                }
                val dur = (System.currentTimeMillis() - t0).coerceAtLeast(1)
                Result(bytes * 8.0 / dur / 1000.0, first, ch.name)
            }
        } catch (_: Exception) { null }
    }
}
