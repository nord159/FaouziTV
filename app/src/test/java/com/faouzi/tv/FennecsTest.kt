package com.faouzi.tv

import com.faouzi.tv.data.FennecsData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FennecsTest {
    private val players = FennecsData.parsePlayers(
        """
        # commentaire
        Riyad Mahrez
        Rayan Aït-Nouri / Rayan Ait-Nouri
        """.trimIndent()
    )

    @Test fun nomsSansAccents() {
        assertEquals(2, players.size)
        assertEquals("Rayan Aït-Nouri", FennecsData.find("Rayan Ait Nouri", players)?.name)
        assertEquals("Riyad Mahrez", FennecsData.find("RIYAD MAHREZ", players)?.name)
        assertNull(FennecsData.find("Kylian Mbappé", players))
    }

    private val board = """
        {"leagues":[{"name":"Saudi Pro League"}],
         "events":[{"id":"701","date":"2026-12-06T17:00Z",
           "competitions":[{"status":{"type":{"state":"post","shortDetail":"FT"}},
             "competitors":[
               {"homeAway":"home","score":"2","team":{"displayName":"Al-Ahli","shortDisplayName":"Al-Ahli"}},
               {"homeAway":"away","score":"1","team":{"displayName":"Al-Hilal","shortDisplayName":"Al-Hilal"}}]}]}]}
    """.trimIndent()

    @Test fun scoreboard() {
        val m = FennecsData.parseScoreboard(board, "ksa.1").single()
        assertEquals("701", m.id)
        assertEquals("post", m.state)
        assertEquals("2 - 1", m.score)
        assertEquals("Saudi Pro League", m.leagueName)
        assertTrue(m.start > 0)
    }

    private val summary = """
        {"rosters":[
           {"homeAway":"home","team":{"displayName":"Al-Ahli"},"roster":[
             {"starter":true,"athlete":{"displayName":"Riyad Mahrez"},
              "stats":[{"name":"totalGoals","value":1},{"name":"goalAssists","value":1},{"name":"totalShots","value":3},{"name":"shotsOnTarget","value":2}]},
             {"starter":false,"subbedIn":true,"athlete":{"displayName":"Inconnu Algérien","flag":{"alt":"Algeria"}},"stats":[]},
             {"starter":true,"athlete":{"displayName":"Autre Joueur","flag":{"alt":"Brazil"}},"stats":[]}]}],
         "keyEvents":[
           {"id":"k1","scoringPlay":true,"type":{"text":"Goal"},"clock":{"displayValue":"34'"},"team":{"displayName":"Al-Ahli"},
            "participants":[{"athlete":{"displayName":"Riyad Mahrez"}},{"athlete":{"displayName":"Autre Joueur"}}]},
           {"id":"k2","scoringPlay":true,"type":{"text":"Goal - Header"},"clock":{"displayValue":"70'"},"team":{"displayName":"Al-Ahli"},
            "text":"Goal! Autre Joueur header. Assisted by Riyad Mahrez with a cross.",
            "participants":[{"athlete":{"displayName":"Autre Joueur"}}]},
           {"id":"k3","type":{"text":"Yellow Card"},"participants":[{"athlete":{"displayName":"Riyad Mahrez"}}]}]}
    """.trimIndent()

    @Test fun butsPassesEtFiche() {
        val s = FennecsData.parseSummary(summary, players)
        assertEquals(2, s.lines.size) // Mahrez + le joueur marqué « Algeria »
        val goal = s.actions.single { !it.assist }
        assertEquals("Riyad Mahrez", goal.player)
        assertEquals("34'", goal.minute)
        val assist = s.actions.single { it.assist }
        assertEquals("k2", assist.eventId)
        val mahrez = s.lines.first { it.player == "Riyad Mahrez" }
        val r = FennecsData.rating(mahrez, 2, 1)
        assertNotNull(r)
        assertTrue(r!! >= 8.0)
        val sub = s.lines.first { it.player == "Inconnu Algérien" }
        assertTrue(sub.played)
        assertFalse(sub.starter)
    }

    @Test fun pasDeNoteSansJouer() {
        val l = FennecsData.Line("X", "T", true, false, false, 0, 0, 0, 0, 0, 0, 0)
        assertNull(FennecsData.rating(l, 1, 0))
    }

    @Test fun antiSpoiler() {
        val m = FennecsData.parseScoreboard(board, "ksa.1").single()
        assertTrue(FennecsData.isWatching(m, listOf("SSC 1 HD", "Football : Al-Ahli - Al-Hilal", "")))
        assertFalse(FennecsData.isWatching(m, listOf("TF1", "Le journal de 20h")))
        assertFalse(FennecsData.isWatching(m, emptyList()))
    }
}
