package com.example.data.supabase

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonQualifier
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import java.lang.reflect.Type

/**
 * Números inteiros que podem chegar do PostgREST como `1` (coluna INTEGER)
 * ou `1.00` (coluna NUMERIC). Na escrita, sempre emite um inteiro sem
 * casas decimais — `1.0` quebra o INSERT com 22P02 quando a coluna é
 * INTEGER (preview AI Studio, 2026-12-09). O Moshi não tem @JsonAdapter
 * de campo (isso é Gson); o caminho dele é @JsonQualifier + Factory,
 * registrada no Moshi.Builder do SupabaseClient.
 */
@JsonQualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class WholeNumber

class WholeNumberAdapter : JsonAdapter<Int>() {
    override fun fromJson(reader: JsonReader): Int {
        return reader.nextDouble().toInt()
    }

    override fun toJson(writer: JsonWriter, value: Int?) {
        if (value == null) writer.nullValue() else writer.value(value)
    }
}

class WholeNumberAdapterFactory : JsonAdapter.Factory {
    override fun create(type: Type, annotations: Set<Annotation>, moshi: Moshi): JsonAdapter<*>? {
        if (annotations.any { it is WholeNumber }) return WholeNumberAdapter()
        return null
    }
}

data class SupabaseProfile(
    val id: String,
    val full_name: String? = null,
    val avatar_url: String? = null,
    val role: String? = null,
    val user_type: String? = null,
    val city: String? = null,
    val phone: String? = null,
    val bio: String? = null,
    val rating: Double? = 0.0,
    val matches_completed: Int? = 0,
    val modalities: String? = null,
    val equipment: String? = null,
    val hourly_rate: Double? = 0.0,
    val level: String? = null,
    val availability: String? = null,
    val certifications: String? = null,
    val contractor_type: String? = null,
    val updated_at: String? = null
)

data class SupabaseMatch(
    val id: String? = null,
    val contractor_id: String? = null,
    val contractor_name: String? = null,
    val referee_id: String? = null,
    val location: String? = null,
    val address: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val modality: String? = "",
    val price: Double? = 0.0,
    val status: String? = "unknown",
    // Duração em horas inteiras. O Moshi serializa um Int como `1` e um
    // Double como `1.0`; o banco rejeita `1.0` com 22P02
    // (invalid_text_representation) quando a coluna duration é INTEGER — o
    // payload que funcionou em 2026-12-08 enviava `"duration": 1`. Por isso
    // o campo é Int? (nunca Double?/Number? — o Moshi nem aceita Number sem
    // adapter explícito). O @WholeNumber aceita na leitura tanto `1`
    // (coluna INTEGER) quanto `1.00` (coluna NUMERIC), e sempre escreve `1`.
    @WholeNumber
    val duration: Int? = 0,
    val date: String? = null,
    val level: String? = "Amador",
    val abacate_billing_id: String? = null,
    val abacate_billing_url: String? = null,
    val abacate_status: String? = null,
    val pix_br_code: String? = null,
    val pix_br_code_base64: String? = null,
    val billing_expires_at: String? = null,
    val contractor_checkin: Boolean? = false,
    val referee_checkin: Boolean? = false,
    // Início/fim reais da partida (migration 7). Sem eles o cronômetro
    // era só memória local e a partida finalizada ficava com 00:00.
    val started_at: String? = null,
    val finished_at: String? = null,
    val created_at: String? = null
)

data class SupabaseMatchEvent(
    val id: String? = null,
    val match_id: String,
    val user_id: String,
    val type: String,
    val minute: Int,
    val description: String,
    // Time do gol ("casa" | "visitante"). Nulo em eventos antigos — na
    // derivação do placar, gol sem time conta para a Casa. Coluna `team`
    // em match_events (migration 7). O Moshi omite nulos na escrita, então
    // eventos sem time continuam funcionando antes da migration 7.
    val team: String? = null,
    val created_at: String? = null
)

data class SupabaseWallet(
    val id: String? = null,
    val user_id: String? = null,
    val balance: Double? = 0.0,
    val pending_balance: Double? = 0.0,
    val updated_at: String? = null
)

/**
 * Avaliação de uma partida. Tabela `public.reviews` (migration 7).
 *
 * A tabela NÃO EXISTIA no banco (ERROR 42P01): o endpoint antigo apontava
 * para `ratings`, que nunca foi criado por nenhuma migration, e o app só
 * gravava a avaliação no Room local — por isso o feedback enviado pelo
 * árbitro no teste ao vivo de 2026-12-09 nunca apareceu para o contratante.
 * Até a migration 7 ser aplicada no Supabase, a escrita remota falha e o
 * app mantém a avaliação só local (com aviso honesto na tela).
 */
data class SupabaseReview(
    val id: String? = null,
    val match_id: String? = null,
    val reviewer_id: String? = null,
    val target_id: String? = null,
    val rating: Float? = 0f,
    val punctuality: Float? = 0f,
    val professionalism: Float? = 0f,
    val comment: String? = null,
    val created_at: String? = null
)

data class SupabaseSignUpRequest(
    val email: String,
    val password: String,
    val data: Map<String, String>? = null
)

data class SupabaseSignInRequest(
    val email: String,
    val password: String
)

data class SupabaseRefreshRequest(val refresh_token: String)

data class SupabaseUser(
    val id: String,
    val email: String? = null,
    val phone: String? = null,
    val user_metadata: Map<String, Any?>? = null
)

data class SupabaseAuthResponse(
    val access_token: String? = null,
    val token_type: String? = null,
    val expires_in: Long? = null,
    val refresh_token: String? = null,
    val user: SupabaseUser? = null,
    val error_description: String? = null,
    val msg: String? = null,
    val message: String? = null
)

data class CriarCobrancaRequest(val matchId: String)

data class CriarCobrancaResponse(
    val success: Boolean,
    val billingId: String? = null,
    val brCode: String? = null,
    val brCodeBase64: String? = null,
    val amount: Long? = null,
    val status: String? = null,
    val expiresAt: String? = null,
    val devMode: Boolean? = null,
    val error: String? = null
)


data class SupabaseChatMessage(
    val id: String? = null,
    val match_id: String,
    val sender_id: String,
    val body: String,
    val created_at: String? = null
)
