package com.example.util

import com.example.data.MatchEventEntity

/**
 * Placar derivado da súmula.
 *
 * Causa raiz da validação ao vivo de 2026-12-09 (partida "Arena Teste
 * Guilherme"): a partida estava "Finalizada", a súmula tinha 1 gol
 * ("Gol de falta camisa 9", 4'), mas nenhum placar aparecia em nenhuma
 * tela — nada no app derivava placar dos eventos de gol.
 *
 * Regra: cada evento de gol conta para o time indicado (`team` =
 * "casa" ou "visitante"). Gol sem time definido conta para a Casa —
 * foi o que o banco confirmou no teste ao vivo (1 gol sem time ->
 * placar 1 x 0). Eventos que não são gol não entram no placar.
 */
data class MatchScore(
    val homeGoals: Int = 0,
    val awayGoals: Int = 0
) {
    val totalGoals: Int get() = homeGoals + awayGoals
}

fun deriveScore(events: List<MatchEventEntity>): MatchScore {
    var home = 0
    var away = 0
    for (ev in events) {
        if (ev.type != "gol") continue
        if (ev.team == "visitante") away++ else home++
    }
    return MatchScore(homeGoals = home, awayGoals = away)
}

/** "Casa 1 x 0 Visitante". */
fun formatScore(score: MatchScore): String =
    "Casa ${score.homeGoals} x ${score.awayGoals} Visitante"

/** Duração em segundos -> "42 min" (ou "1h 05min" acima de 1h). */
fun formatMatchDuration(totalSeconds: Long): String {
    if (totalSeconds <= 0) return "Duração não registrada"
    val mins = totalSeconds / 60
    return if (mins < 60) "$mins min" else "${mins / 60}h ${"%02d".format(mins % 60)}min"
}
