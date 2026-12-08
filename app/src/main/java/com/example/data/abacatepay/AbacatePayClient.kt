package com.example.data.abacatepay

import android.util.Log
import com.example.data.supabase.SupabaseClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pagamentos PIX via Edge Function. A chave privada nunca é enviada ao aplicativo. */
class AbacatePayClient(private val supabaseClient: SupabaseClient) {

    companion object {
        private const val TAG = "AbacatePayClient"
    }

    suspend fun createBilling(
        matchId: String,
        amountReais: Double
    ): Result<AbacateBillingData> = withContext(Dispatchers.IO) {
        if (matchId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Identificador da partida ausente."))
        }
        if (!amountReais.isFinite() || amountReais < 1.0) {
            return@withContext Result.failure(IllegalArgumentException("Valor da partida inválido."))
        }

        // Dados pessoais não são necessários para criar a cobrança PIX transparente.
        // O servidor determina preço e titular a partir da partida e do JWT autenticado.
        try {
            supabaseClient.criarCobrancaServidor(matchId).fold(
                onSuccess = { response ->
                    val billingId = response.billingId
                    val brCode = response.brCode
                    if (billingId.isNullOrBlank() || brCode.isNullOrBlank()) {
                        Result.failure(IllegalStateException("O servidor não retornou os dados PIX completos."))
                    } else {
                        Result.success(
                            AbacateBillingData(
                                id = billingId,
                                brCode = brCode,
                                brCodeBase64 = response.brCodeBase64,
                                amount = response.amount ?: (amountReais * 100).toLong(),
                                status = response.status ?: "PENDING",
                                expiresAt = response.expiresAt,
                                devMode = response.devMode ?: false,
                                externalId = matchId
                            )
                        )
                    }
                },
                onFailure = { Result.failure(it) }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao criar PIX no backend", e)
            Result.failure(e)
        }
    }

    /** Consulta apenas o estado persistido pelo webhook; a UI nunca marca pagamento como pago. */
    suspend fun checkBillingStatus(matchId: String): Result<String> = withContext(Dispatchers.IO) {
        supabaseClient.fetchMatches().map { matches ->
            val match = matches.firstOrNull { it.id == matchId }
                ?: throw IllegalStateException("Partida não encontrada no servidor.")
            match.abacate_status ?: "PENDING"
        }
    }
}
