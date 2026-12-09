package com.example

import com.example.util.checkinBlockedReason
import com.example.util.friendlyServerError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regressão do reteste do preview (2026-12-09): o check-in do contratante
 * numa partida em awaiting_payment devolvia o JSON cru do PostgREST
 * {"code":"P0001",...,"message":"Check-in do contratante inválido."} e o
 * banner ficava grudado na tela de login. Estes testes garantem que nenhum
 * JSON cru chega ao usuário e que o check-in é bloqueado na tela antes de
 * tocar no servidor.
 */
class FriendlyErrorsTest {

    @Test
    fun checkinContractorRawJsonBecomesFriendlyMessage() {
        val raw = """{"code":"P0001","details":null,"hint":null,"message":"Check-in do contratante inválido."}"""
        val result = friendlyServerError(raw, "Fallback.")
        assertEquals(
            "Check-in indisponível: a partida ainda aguarda a confirmação do pagamento.",
            result
        )
        assertTrue("nenhum JSON pode vazar para o usuário", "{" !in result)
    }

    @Test
    fun checkinRefereeRawJsonBecomesFriendlyMessage() {
        val raw = """{"code":"P0001","details":null,"hint":null,"message":"Check-in do árbitro inválido."}"""
        assertEquals(
            "Check-in indisponível: a partida ainda não foi confirmada.",
            friendlyServerError(raw, "Fallback.")
        )
    }

    @Test
    fun unknownRawJsonFallsBackToGenericMessage() {
        val raw = """{"code":"22P02","details":null,"hint":null,"message":"invalid input syntax for type integer: \"1.0\""}"""
        assertEquals("Algo deu errado.", friendlyServerError(raw, "Algo deu errado."))
    }

    @Test
    fun friendlyMessagePassesThroughUnchanged() {
        val msg = "A partida só pode iniciar após os dois check-ins."
        assertEquals(msg, friendlyServerError(msg, "Fallback."))
    }

    @Test
    fun nullOrBlankReturnsFallback() {
        assertEquals("Fallback.", friendlyServerError(null, "Fallback."))
        assertEquals("Fallback.", friendlyServerError("   ", "Fallback."))
    }

    @Test
    fun networkFailureBecomesOfflineMessage() {
        val result = friendlyServerError(
            "Unable to resolve host \"xyz.supabase.co\": No address associated with hostname",
            "Fallback."
        )
        assertEquals("Sem conexão com o servidor. Verifique a internet e tente novamente.", result)
    }

    @Test
    fun checkinBlockedWhileAwaitingPayment() {
        assertEquals(
            "Check-in liberado após a confirmação do pagamento.",
            checkinBlockedReason("awaiting_payment")
        )
        assertEquals(
            "Check-in liberado após a confirmação do pagamento.",
            checkinBlockedReason("pendente")
        )
    }

    @Test
    fun checkinBlockedWhileOpenWaitingReferee() {
        assertEquals(
            "Check-in liberado após o árbitro aceitar a partida.",
            checkinBlockedReason("aberta")
        )
    }

    @Test
    fun checkinAllowedWhenAcceptedOrInProgress() {
        assertNull(checkinBlockedReason("aceita"))
        assertNull(checkinBlockedReason("em_andamento"))
    }
}
