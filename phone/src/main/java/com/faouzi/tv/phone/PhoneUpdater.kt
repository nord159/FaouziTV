package com.faouzi.tv.phone

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.faouzi.tv.BuildConfig
import com.faouzi.tv.data.XtreamApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File

/**
 * Mises à jour de la version téléphone. Elle a sa propre Release (étiquette « telephone ») : la Release
 * « latest » reste celle de la Fire TV, dont l'app installe un APK pris dans cette Release.
 */
object PhoneUpdater {
    const val TAG = "telephone"
    const val APK = "FaouziTV-Telephone.apk"

    data class Info(val versionCode: Int, val url: String, val notes: String)

    /** Nouvelle version trouvée au démarrage (affichée dans Réglages). */
    var available by mutableStateOf<Info?>(null)

    /** « FaouziTV Téléphone 1.0.12 » → 12. */
    fun versionCodeOf(name: String): Int? = name.trim().substringAfterLast('.').filter { it.isDigit() }.toIntOrNull()

    suspend fun check(): Info? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/tags/$TAG")
                .header("Accept", "application/vnd.github+json")
                .build()
            XtreamApi.http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@withContext null
                val o = JSONObject(r.body!!.string())
                val code = versionCodeOf(o.optString("name")) ?: return@withContext null
                val assets = o.optJSONArray("assets") ?: return@withContext null
                var url: String? = null
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name") == APK) url = a.optString("browser_download_url")
                }
                if (url == null || code <= BuildConfig.VERSION_CODE) null else Info(code, url, o.optString("body"))
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun checkInBackground() {
        available = check()
    }

    suspend fun download(context: Context, info: Info, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "FaouziTV-Telephone-${info.versionCode}.apk")
        XtreamApi.http.newCall(Request.Builder().url(info.url).build()).execute().use { r ->
            if (!r.isSuccessful) throw Exception("Téléchargement impossible (${r.code})")
            val body = r.body!!
            val total = body.contentLength()
            body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) withContext(Dispatchers.Main) { onProgress(done.toFloat() / total) }
                    }
                }
            }
        }
        file
    }

    /** false si l'autorisation « Installer des applis inconnues » manque (le réglage s'ouvre). */
    fun install(context: Context, file: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            try {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) { }
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}
