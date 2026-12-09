package com.faouzi.tv

import com.faouzi.tv.data.Tags
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoAdultContentTest {
    @Test fun pornRemoved() {
        assertTrue(Tags.isAdult("FR | XXX"))
        assertTrue(Tags.isAdult("ADULTES +18"))
        assertTrue(Tags.isAdult("FOR ADULTS"))
        assertTrue(Tags.isAdultTitle("Hot channel XXX"))
        assertTrue(Tags.isAdultTitle("Dorcel TV"))
    }

    @Test fun moviesForGrownUpsStay() {
        // Interdits aux mineurs mais pas du porno : on les garde (choix de NORDINE)
        assertFalse(Tags.isAdultTitle("Film 18+"))
        assertFalse(Tags.isAdultTitle("Saw X"))
        assertFalse(Tags.isAdult("FR | Films +18"))
        assertFalse(Tags.isAdult("FR | Horreur -16"))
        assertFalse(Tags.isAdult("FR | Thriller +18"))
        assertFalse(Tags.isAdult("FR | Animation adulte"))
        assertFalse(Tags.isAdultTitle("South Park"))
        assertFalse(Tags.isAdultTitle("Le Roi lion"))
    }
}
