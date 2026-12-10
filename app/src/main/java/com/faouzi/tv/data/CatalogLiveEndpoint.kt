package com.faouzi.tv.data

import okhttp3.HttpUrl.Companion.toHttpUrl

/** Construction de l’URL normale du Direct, sans modifier l’identité du client ni les droits. */
internal object CatalogLiveEndpoint {
    fun url(server: String, user: String, pass: String, streamId: Int, ext: String): String {
        val base = server.trimEnd('/').toHttpUrl()
        return base.newBuilder().query(null).fragment(null)
            .addPathSegment("live")
            .addPathSegment(user)
            .addPathSegment(pass)
            .addPathSegment("$streamId.$ext")
            .build().toString()
    }

    fun knownFormats(values: List<String>): Set<String> = values.mapNotNull {
        when (it.trim().lowercase(java.util.Locale.ROOT)) {
            "ts", "mpegts" -> "ts"
            "m3u8", "hls" -> "m3u8"
            else -> null
        }
    }.toSet()

    fun supportedFormats(preferred: List<String>, declared: Set<String>): List<String> =
        if (declared.isEmpty()) preferred else preferred.filter { it in declared }
}
