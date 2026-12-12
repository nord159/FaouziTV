package com.faouzi.tv.data

import java.text.Normalizer
import java.util.Locale

internal object AlgeriaMedia {
    data class Pick(val title: String, val detail: String, val youtubeId: String)
    val youtube = listOf(
        Pick("Algérie vue du ciel", "Voyage · Yann Arthus-Bertrand", "BDC9e03kGuI"),
        Pick("J’irai dormir chez vous · Algérie", "Voyage · Antoine de Maximy", "fS3nXNoMyGo"),
        Pick("Algérie : Grand Ble(u), Grand Sud", "Paysages · Pierre Brouwers", "S0dcuRiQ49s"),
        Pick("La Casbah, gardienne de la mémoire d’Alger", "Patrimoine · France 24", "suRGVnSPkjQ"),
        Pick("Timgad", "Patrimoine · UNESCO", "sleKFfvj9I4"),
        Pick("Tassili n’Ajjer", "Patrimoine · UNESCO", "dEtnJHeocKg"),
        Pick("5 juillet 1962 : l’Algérie devient indépendante", "Histoire · France 24", "uJRX_tLZ0tU"),
        Pick("Easy Algérie : une cuisine de tous les jours", "Cuisine · TV5MONDE", "lV9gaazcr2A"),
        Pick("Le couscous, un patrimoine partagé", "Cuisine · UNESCO", "8q3DFyrljSo"),
        Pick("D’Oran à Barbès, histoire du raï", "Musique · TV5MONDE", "Xp2qeMh1zbc"),
        Pick("Finale Sénégal–Algérie · CAN 2019", "Archives sportives · CAF", "jYSAoLG1G_8"),
        Pick("Tous les buts de l’Algérie à la CAN 2019", "Archives sportives · beIN SPORTS", "d1UfpTNw5EU"),
    )
    private val places = Regex("\\b(algerie|algeria|algeriens?|algeriennes?|algerian|alger|algiers|oran|kabylie|tlemcen|ghardaia|tassili|hoggar|tamanrasset|djanet|bejaia|annaba)\\b")
    private fun normalized(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
    fun related(title: String, description: String): Boolean {
        val t = normalized(title)
        val p = normalized(description)
        return places.containsMatchIn(t) || places.findAll(p).map { it.value }.distinct().take(2).count() >= 2 ||
            Regex("\\b(en|sur|de l.?) (algerie|kabylie)\\b").containsMatchIn(p)
    }
}
