package com.faouzi.tv

import com.faouzi.tv.data.Tags
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoAdultContentTest {
    @Test fun adultCategoriesAndTitles() {
        assertTrue(Tags.isAdult("FR | XXX"))
        assertTrue(Tags.isAdult("ADULTES +18"))
        assertTrue(Tags.isAdultTitle("Hot channel XXX"))
        assertTrue(Tags.isAdultTitle("Film 18+"))
    }

    @Test fun cartoonsForGrownUpsStay() {
        // « Animation adulte » (South Park, Rick et Morty) n'est pas du contenu pour adultes
        assertFalse(Tags.isAdult("FR | Animation adulte"))
        assertFalse(Tags.isAdultTitle("South Park"))
        assertFalse(Tags.isAdultTitle("Le Roi lion"))
    }
}
