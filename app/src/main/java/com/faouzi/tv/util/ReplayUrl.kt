package com.faouzi.tv.util

import java.util.Locale

/** Adresse de replay Xtream Codes : /timeshift/{user}/{pass}/{minutes}/{AAAA-MM-JJ:HH-MM}/{chaîne}.ts (fonction pure, testée). */
object ReplayUrl {
    private val raw = Regex("""(\d{4}-\d{2}-\d{2})[ T](\d{2}):(\d{2})""")

    /** Début au format du fournisseur (heure de SON serveur). Sans heure fournie, l'heure locale de la TV. */
    fun startParam(startRaw: String, startMs: Long): String {
        raw.find(startRaw)?.let { m -> return "${m.groupValues[1]}:${m.groupValues[2]}-${m.groupValues[3]}" }
        return java.text.SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US).format(java.util.Date(startMs))
    }

    /** Durée en minutes, arrondie au-dessus (au moins 1). */
    fun minutes(startMs: Long, endMs: Long): Int = (((endMs - startMs).coerceAtLeast(60_000L) + 59_999L) / 60_000L).toInt()

    fun build(server: String, user: String, pass: String, streamId: Int, startRaw: String, startMs: Long, endMs: Long): String {
        fun seg(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        return "${server.trimEnd('/')}/timeshift/${seg(user)}/${seg(pass)}/${minutes(startMs, endMs)}/${startParam(startRaw, startMs)}/$streamId.ts"
    }
}
