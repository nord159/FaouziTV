package com.faouzi.tv.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.faouzi.tv.data.XtreamApi
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * Pause du direct : pendant la pause, le flux de la chaîne (format TS) est enregistré dans un fichier
 * sur la Fire TV. À la reprise, on lit ce fichier pendant qu'il continue de se remplir : on regarde
 * « en différé » depuis l'instant de la pause. Une seule connexion au fournisseur à la fois.
 */
class TimeshiftRecorder(context: Context, private val url: String) {
    val file: File = File(context.cacheDir, "timeshift-${java.util.UUID.randomUUID()}.ts")
    @Volatile var written = 0L
        private set
    /** Plus rien ne sera écrit (arrêt, fin du flux, erreur, place maximale atteinte). */
    @Volatile var finished = false
        private set
    @Volatile var stopped = false
        private set
    @Volatile var error: String? = null
        private set
    private val maxBytes: Long
    private var thread: Thread? = null
    @Volatile private var call: okhttp3.Call? = null

    init {
        // Jamais plus de 2 Go, et toujours 400 Mo de libres sur l'appareil
        val free = context.cacheDir.usableSpace - 400L * 1024 * 1024
        maxBytes = free.coerceIn(0L, 2L * 1024 * 1024 * 1024)
    }

    @Synchronized fun start() {
        if (stopped || thread != null) return
        thread = Thread({ run() }, "timeshift").apply { isDaemon = true; start() }
    }

    private fun run() {
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true).followSslRedirects(true)
            .build()
        try {
            FileOutputStream(file).use { out ->
                val buf = ByteArray(64 * 1024)
                var attempts = 0
                // Réessayer uniquement avant le premier octet. Après une coupure, concaténer un
                // nouveau flux TS peut casser les horodatages et figer la lecture du fichier.
                while (!stopped && written < maxBytes && attempts < 3) {
                    attempts++
                    try {
                        val req = Request.Builder().url(url).header("User-Agent", XtreamApi.USER_AGENT).build()
                        val c = client.newCall(req).also { call = it }
                        if (stopped) break
                        c.execute().use { resp ->
                            if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
                            val input = resp.body?.byteStream() ?: throw java.io.IOException("Flux vide")
                            while (!stopped && written < maxBytes) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                written += n
                            }
                        }
                    } catch (_: java.io.IOException) {
                        if (stopped) break
                    } finally {
                        call = null
                    }
                    if (stopped || written >= maxBytes) break
                    if (written > 0) {
                        error = "Le flux du différé s’est interrompu."
                        break
                    }
                    if (attempts < 3) Thread.sleep(1000L * attempts)
                }
                if (!stopped && written == 0L) {
                    error = "La pause du direct n’est pas disponible sur ce flux."
                }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (_: java.io.IOException) {
            if (!stopped) error = "Impossible d’enregistrer la pause du direct."
        } finally {
            finished = true
            if (stopped) file.delete()
        }
    }

    @Synchronized fun stop() {
        stopped = true
        finished = true
        try { call?.cancel() } catch (_: Exception) { }
        thread?.interrupt()
        thread = null
        file.delete()
    }
}

/** Lit le fichier de la pause du direct, en attendant les octets qui arrivent encore. */
@OptIn(UnstableApi::class)
class GrowingFileDataSource(private val rec: TimeshiftRecorder) : BaseDataSource(false) {
    private var raf: RandomAccessFile? = null
    private var uri: Uri? = null
    private var pos = 0L

    class Factory(private val rec: TimeshiftRecorder) : DataSource.Factory {
        override fun createDataSource(): DataSource = GrowingFileDataSource(rec)
    }

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        // Le fichier peut ne pas encore exister si l'enregistrement démarre à peine
        var waited = 0
        while (!rec.file.exists() && !rec.finished && waited < 200) { Thread.sleep(50); waited++ }
        raf = RandomAccessFile(rec.file, "r").also { it.seek(dataSpec.position) }
        pos = dataSpec.position
        transferStarted(dataSpec)
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val f = raf ?: return C.RESULT_END_OF_INPUT
        var waited = 0
        // Pas encore d'octets : on attend l'enregistrement (au plus 20 s)
        while (pos >= rec.written) {
            if (rec.finished || rec.stopped || waited >= 400) return C.RESULT_END_OF_INPUT
            try { Thread.sleep(50) } catch (_: InterruptedException) { return C.RESULT_END_OF_INPUT }
            waited++
        }
        val n = f.read(buffer, offset, minOf(length.toLong(), rec.written - pos).toInt())
        if (n < 0) return C.RESULT_END_OF_INPUT
        pos += n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        try { raf?.close() } catch (_: Exception) { }
        raf = null
        if (uri != null) { uri = null; transferEnded() }
    }
}
