package com.faouzi.tv

import com.faouzi.tv.util.OrderList
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderListTest {
    @Test fun ordreChoisiPuisNouveautesALaFin() {
        val items = listOf("a", "b", "c", "d")
        assertEquals(items, OrderList.apply(items, emptyList()) { it })
        assertEquals(listOf("c", "a", "b", "d"), OrderList.apply(items, listOf("c", "a", "b")) { it })
        assertEquals(listOf("d", "a", "b", "c"), OrderList.apply(items, listOf("x", "d")) { it })
    }

    @Test fun deplacer() {
        assertEquals(listOf("b", "a", "c") to 0, OrderList.move(listOf("a", "b", "c"), 1, -1))
        assertEquals(listOf("a", "c", "b") to 2, OrderList.move(listOf("a", "b", "c"), 1, 1))
        assertEquals(listOf("a", "b") to 0, OrderList.move(listOf("a", "b"), 0, -1))
    }
}
