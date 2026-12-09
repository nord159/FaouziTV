package com.faouzi.tv.util

import java.text.Normalizer
import java.util.Locale

/** Reconnaît un vrai événement sportif (match, course, Grand Prix…) dans un titre du guide TV. */
object SportTitle {
    private val event = Regex(
        "\\b(match|ligue 1|ligue 2|ligue des champions|champions league|europa|conference league|premier league|liga|serie a|bundesliga|" +
            "coupe|cup|can 20\\d\\d|mondial|euro 20\\d\\d|top 14|six nations|tournoi|rugby|tennis|roland|wimbledon|open d|atp|wta|" +
            "formule 1|f1|grand prix|motogp|moto gp|nba|basket|euroleague|handball|volley|cyclisme|tour de france|boxe|ufc|mma|" +
            "athletisme|jeux olympiques|ski|biathlon|golf|derby|classico|finale|demi finale|quart de finale)\\b"
    )
    private val versus = Regex("\\S\\s+(vs\\.?|v|-|/|–)\\s+\\S")
    /** Magazines et résumés : pas des événements. */
    private val notEvent = Regex("\\b(magazine|mag|resume|resumes|replay|best of|meilleurs moments|journal|talk|debrief|avant match|apres match|l equipe du soir|top buts|zap)\\b")

    private fun norm(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace(Regex("[^a-z0-9/\\-–. ]+"), " ").replace(Regex("\\s+"), " ").trim()

    fun isEvent(title: String): Boolean {
        val t = norm(title)
        if (t.isEmpty() || notEvent.containsMatchIn(t)) return false
        return event.containsMatchIn(t) || versus.containsMatchIn(t)
    }
}
