package com.example.data.abacatepay

/** Regras conservadoras para impedir emissão duplicada de PIX após resposta inconclusiva. */
object PaymentRetryPolicy {
    fun canCreateBilling(abacateStatus: String?, billingId: String?): Boolean {
        if (!billingId.isNullOrBlank()) return false
        val state = abacateStatus?.trim()?.uppercase()
        return state.isNullOrEmpty() || state == "ERROR"
    }

    fun canManuallyRetry(abacateStatus: String?, billingId: String?): Boolean {
        return billingId.isNullOrBlank() && abacateStatus?.trim()?.equals("ERROR", ignoreCase = true) == true
    }
}
