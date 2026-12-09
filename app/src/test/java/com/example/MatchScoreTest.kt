package com.example

import com.example.data.MatchEventEntity
import com.example.util.deriveScore
import com.example.util.formatMatchDuration
import com.example.util.formatScore
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Regressão da validação ao vivo de 2026-12-09 (partida "Arena Teste
 * Guilherme"): a súmula tinha 1 gol ("Gol de falta camisa 9", 4') e a
 * partida estava "Finalizada", mas nenhum placar aparecia em nenhuma
 * tela. O placar agora é derivado dos eventos de gol: gol com time
 * "visitante" conta para o Visitante; gol sem time (ou "casa") conta
 * para a Casa — o banco confirmou 1 gol sem time -> placar 1 x 0.
 */
class MatchScoreTest {

    private fun goal(minute: Int, team: String? = null) =
        MatchEventEntity(matchId = "m1", type = "gol", minute = minute, description = "Gol", team = team)

    @Test
    fun singleGoalWithoutTeamIsHomeGoal() {
        // Exatamente o caso do teste ao vivo: 1 gol, sem time.
        val events = listOf(
            MatchEventEntity(matchId = "m1", type = "cartao_amarelo", minute = 1, description = "inlsinho"),
            goal(minute = 4)
        )
        val score = deriveScore(events)
        assertEquals(1, score.homeGoals)
        assertEquals(0, score.awayGoals)
        assertEquals("Casa 1 x 0 Visitante", formatScore(score))
    }

    @Test
    fun awayGoalCountsForAway() {
        val score = deriveScore(listOf(goal(minute = 10, team = "visitante")))
        assertEquals(0, score.homeGoals)
        assertEquals(1, score.awayGoals)
        assertEquals("Casa 0 x 1 Visitante", formatScore(score))
    }

    @Test
    fun mixedGoalsSumPerTeam() {
        val events = listOf(
            goal(3, "casa"),
            goal(12, "visitante"),
            goal(30, "casa"),
            goal(44), // sem time -> Casa
            MatchEventEntity(matchId = "m1", type = "cartao_vermelho", minute = 50, description = "Expulsão")
        )
        val score = deriveScore(events)
        assertEquals(3, score.homeGoals)
        assertEquals(1, score.awayGoals)
        assertEquals(4, score.totalGoals)
        assertEquals("Casa 3 x 1 Visitante", formatScore(score))
    }

    @Test
    fun noGoalsIsZeroZero() {
        val score = deriveScore(emptyList())
        assertEquals(0, score.homeGoals)
        assertEquals(0, score.awayGoals)
        assertEquals("Casa 0 x 0 Visitante", formatScore(score))
    }

    @Test
    fun nonGoalEventsDoNotCount() {
        val events = listOf(
            MatchEventEntity(matchId = "m1", type = "falta", minute = 5, description = "Falta dura"),
            MatchEventEntity(matchId = "m1", type = "cartao_amarelo", minute = 6, description = "Amarelo")
        )
        assertEquals(0, deriveScore(events).totalGoals)
    }

    @Test
    fun durationFormatsHonestly() {
        assertEquals("Duração não registrada", formatMatchDuration(0))
        assertEquals("42 min", formatMatchDuration(42 * 60))
        assertEquals("1h 05min", formatMatchDuration(65 * 60))
    }
}
