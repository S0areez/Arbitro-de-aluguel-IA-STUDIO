package com.example.data.supabase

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
    val duration: Double? = 0.0,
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
    val created_at: String? = null
)

data class SupabaseMatchEvent(
    val id: String? = null,
    val match_id: String,
    val user_id: String,
    val type: String,
    val minute: Int,
    val description: String,
    val created_at: String? = null
)

data class SupabaseWallet(
    val id: String? = null,
    val user_id: String? = null,
    val balance: Double? = 0.0,
    val pending_balance: Double? = 0.0,
    val updated_at: String? = null
)

data class SupabaseRating(
    val id: String? = null,
    val match_id: String? = null,
    val reviewer_id: String? = null,
    val referee_id: String? = null,
    val rating: Float? = 0f,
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
