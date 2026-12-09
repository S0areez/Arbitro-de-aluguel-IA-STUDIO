package com.example.data.supabase

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Query

interface SupabaseApi {

    @GET("rest/v1/profiles")
    suspend fun getProfiles(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("select") select: String = "id,full_name,avatar_url,role,user_type,city,phone,bio,rating,matches_completed,modalities,equipment,hourly_rate,level,availability,certifications,contractor_type,updated_at"
    ): Response<List<SupabaseProfile>>

    @GET("rest/v1/profiles")
    suspend fun getProfileById(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("id") idFilter: String,
        @Query("select") select: String = "id,full_name,avatar_url,role,user_type,city,phone,bio,rating,matches_completed,modalities,equipment,hourly_rate,level,availability,certifications,contractor_type,updated_at"
    ): Response<List<SupabaseProfile>>

    @PATCH("rest/v1/profiles")
    suspend fun updateProfile(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("id") idFilter: String,
        @Body updates: Map<String, @JvmSuppressWildcards Any>
    ): Response<Unit>

    @POST("auth/v1/signup")
    suspend fun signUp(
        @Header("apikey") apiKey: String,
        @Body request: SupabaseSignUpRequest
    ): Response<SupabaseAuthResponse>

    @POST("auth/v1/token")
    suspend fun signIn(
        @Header("apikey") apiKey: String,
        @Query("grant_type") grantType: String = "password",
        @Body request: SupabaseSignInRequest
    ): Response<SupabaseAuthResponse>

    @POST("auth/v1/token")
    suspend fun refreshSession(
        @Header("apikey") apiKey: String,
        @Query("grant_type") grantType: String = "refresh_token",
        @Body request: SupabaseRefreshRequest
    ): Response<SupabaseAuthResponse>

    @GET("rest/v1/matches")
    suspend fun getMatches(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("select") select: String = "*",
        @Query("order") order: String = "created_at.desc"
    ): Response<List<SupabaseMatch>>

    @POST("rest/v1/matches")
    suspend fun createMatch(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Prefer") prefer: String = "return=representation",
        @Body match: SupabaseMatch
    ): Response<List<SupabaseMatch>>

    @PATCH("rest/v1/matches")
    suspend fun updateMatch(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("id") idFilter: String,
        @Header("Prefer") prefer: String = "return=representation",
        @Body updates: Map<String, @JvmSuppressWildcards Any>
    ): Response<List<SupabaseMatch>>

    @GET("rest/v1/match_events")
    suspend fun getMatchEvents(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("select") select: String = "*",
        @Query("order") order: String = "created_at.asc"
    ): Response<List<SupabaseMatchEvent>>

    @POST("rest/v1/rpc/accept_match_as_referee")
    suspend fun acceptMatchAsReferee(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Body request: Map<String, String>
    ): Response<Map<String, Any>>

    @POST("rest/v1/match_events")
    suspend fun createMatchEvent(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Prefer") prefer: String = "return=representation",
        @Body event: SupabaseMatchEvent
    ): Response<List<SupabaseMatchEvent>>

    @GET("rest/v1/match_messages")
    suspend fun getMatchMessages(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("match_id") matchId: String,
        @Query("select") select: String = "id,match_id,sender_id,body,created_at",
        @Query("order") order: String = "created_at.asc"
    ): Response<List<SupabaseChatMessage>>

    @POST("rest/v1/match_messages")
    suspend fun createMatchMessage(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Prefer") prefer: String = "return=representation",
        @Body message: SupabaseChatMessage
    ): Response<List<SupabaseChatMessage>>

    @GET("rest/v1/wallets")
    suspend fun getWallets(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("select") select: String = "*"
    ): Response<List<SupabaseWallet>>

    @GET("rest/v1/reviews")
    suspend fun getReviews(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("match_id") matchId: String? = null,
        @Query("select") select: String = "*",
        @Query("order") order: String = "created_at.desc"
    ): Response<List<SupabaseReview>>

    @POST("rest/v1/reviews")
    suspend fun createReview(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Prefer") prefer: String = "return=representation",
        @Body review: SupabaseReview
    ): Response<List<SupabaseReview>>

    @POST("functions/v1/criar-cobranca")
    suspend fun criarCobranca(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Body request: CriarCobrancaRequest
    ): Response<CriarCobrancaResponse>
}
