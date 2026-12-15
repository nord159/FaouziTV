package com.faouzi.tv.util

/** Ordre choisi par l'utilisateur pour ses catégories (fonctions pures, testées). */
object OrderList {
    /** Range [items] selon [order] (liste de clés). Ce qui n'est pas dans [order] (nouvelle catégorie) va à la fin, dans l'ordre d'origine. */
    fun <T> apply(items: List<T>, order: List<String>, key: (T) -> String): List<T> {
        if (order.isEmpty()) return items
        val rank = HashMap<String, Int>()
        order.forEachIndexed { i, k -> rank.putIfAbsent(k, i) }
        return items.withIndex()
            .sortedWith(compareBy({ rank[key(it.value)] ?: Int.MAX_VALUE }, { it.index }))
            .map { it.value }
    }

    /** Déplace l'élément [from] d'une case vers le haut (delta = -1) ou le bas (+1). Renvoie la liste et la nouvelle position. */
    fun <T> move(list: List<T>, from: Int, delta: Int): Pair<List<T>, Int> {
        val to = from + delta
        if (from !in list.indices || to !in list.indices) return list to from
        val out = list.toMutableList()
        val x = out.removeAt(from)
        out.add(to, x)
        return out to to
    }
}
