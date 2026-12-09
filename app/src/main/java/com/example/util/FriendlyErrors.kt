package com.example.util

/**
 * Traduz erros brutos do backend (PostgREST/RPC) para mensagens amigáveis em PT-BR.
 *
 * O PostgREST devolve o corpo do erro como JSON cru, por exemplo:
 *   {"code":"P0001","details":null,"hint":null,"message":"Check-in do contratante inválido."}
 * Esse JSON nunca pode chegar ao usuário — ele vaza detalhe de implementação e
 * não explica o que fazer. Esta função garante que a saída nunca pareça JSON.
 *
 * Regras:
 * - Mensagens já amigáveis (sem cara de JSON) passam direto.
 * - Erros de check-in do trigger do banco (P0001) viram explicação de estado.
 * - Falha de rede vira aviso de conexão.
 * - Qualquer outro JSON cru vira o [fallback] genérico.
 */
fun friendlyServerError(raw: String?, fallback: String): String {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return fallback

    val lower = text.lowercase()
    if ("check-in do contratante inválido" in lower || "check-in do contratante invalido" in lower) {
        return "Check-in indisponível: a partida ainda aguarda a confirmação do pagamento."
    }
    if ("check-in do árbitro inválido" in lower || "check-in do arbitro inválido" in lower ||
        "check-in do arbitro invalido" in lower
    ) {
        return "Check-in indisponível: a partida ainda não foi confirmada."
    }
    if ("p0001" in lower) {
        return "Ação indisponível no momento: a partida ainda não está no estado certo para isso."
    }
    if ("unable to resolve host" in lower || "failed to connect" in lower ||
        "network" in lower || "timeout" in lower || "timed out" in lower ||
        "sem conexão" in lower
    ) {
        return "Sem conexão com o servidor. Verifique a internet e tente novamente."
    }
    if ("invalid login credentials" in lower) {
        return "E-mail ou senha inválidos."
    }

    // JSON cru do PostgREST: nunca exibir. Se a mensagem embutida for texto
    // legível e humano (ex.: o texto de um RAISE do banco, já traduzido
    // acima), usa ela; senão — inclusive jargão técnico do Postgres como
    // "invalid input syntax" — usa o fallback.
    if (text.startsWith("{") || text.startsWith("[")) {
        val embedded = Regex("\"message\"\\s*:\\s*\"([^\"]+)\"").find(text)?.groupValues?.getOrNull(1)
        if (embedded != null && embedded.isNotBlank()) {
            val technicalTokens = listOf(
                "invalid input", "syntax", "violates", "duplicate key",
                "null value", "type integer", "type uuid", "does not exist",
                "relation \"", "column \"", "permission denied"
            )
            if (technicalTokens.none { it in embedded.lowercase() }) {
                return friendlyServerError(embedded, fallback)
            }
        }
        return fallback
    }

    return text
}

/**
 * Motivo pelo qual o check-in está bloqueado para uma partida neste [status],
 * ou null quando o check-in está liberado.
 *
 * Espelha a regra do trigger do banco (migration 3): o check-in só é aceito
 * quando a partida está "aceita" ou "em_andamento". Qualquer outro estado
 * rejeita no servidor com P0001 — por isso o botão é desabilitado na tela
 * em vez de deixar o usuário tocar e receber erro.
 */
fun checkinBlockedReason(status: String): String? = when (status.lowercase()) {
    "aceita", "em_andamento" -> null
    "awaiting_payment", "pendente", "pending_payment" ->
        "Check-in liberado após a confirmação do pagamento."
    "aberta" ->
        "Check-in liberado após o árbitro aceitar a partida."
    "a_caminho" ->
        "Check-in disponível quando a partida estiver aceita."
    "finalizada", "cancelada" ->
        "Check-in encerrado para esta partida."
    else -> "Check-in indisponível para esta partida no momento."
}
