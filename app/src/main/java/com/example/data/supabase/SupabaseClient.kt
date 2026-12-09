package com.example.data.supabase

import android.content.Context
import android.util.Log
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

/** Cliente Supabase: usa sempre o JWT autenticado do usuário nas operações protegidas. */
class SupabaseClient private constructor(context: Context) {

    companion object {
        private const val TAG = "SupabaseClient"
        const val DEFAULT_SUPABASE_URL = "https://loueswohgxxhstqjmvgp.supabase.co/"

        @Volatile
        private var instance: SupabaseClient? = null

        fun getInstance(context: Context): SupabaseClient {
            return instance ?: synchronized(this) {
                instance ?: SupabaseClient(context.applicationContext).also { instance = it }
            }
        }
    }

    private val sessionStore = SecureSessionStore(context)
    private val refreshMutex = Mutex()
    private val moshi: Moshi = Moshi.Builder()
        .add(WholeNumberAdapterFactory())
        .addLast(KotlinJsonAdapterFactory()).build()

    // Nunca registrar headers ou corpos: podem conter senha, CPF, JWT e dados de pagamento.
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    val supabaseUrl: String = DEFAULT_SUPABASE_URL

    // A anon key é uma chave pública do Supabase. RLS continua obrigatória; service_role nunca vai ao APK.
    val supabaseAnonKey: String =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImxvdWVzd29oZ3h4aHN0cWptdmdwIiwicm9sZSI6ImFub24iLCJpYXQiOjE3NzY2NzE3MDgsImV4cCI6MjA5MjI0NzcwOH0.2AlOwYpN6YvfOPDeGCt2g8qzqkGxc-1EeoDTRGl3-mI"

    val supabaseKt: io.github.jan.supabase.SupabaseClient by lazy {
        createSupabaseClient(supabaseUrl = supabaseUrl, supabaseKey = supabaseAnonKey) {
            install(Auth)
            install(Postgrest)
            install(Realtime)
        }
    }

    private val api: SupabaseApi = Retrofit.Builder()
        .baseUrl(if (supabaseUrl.endsWith("/")) supabaseUrl else "$supabaseUrl/")
        .client(httpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(SupabaseApi::class.java)

    fun hasConfiguredKey(): Boolean =
        supabaseAnonKey.isNotBlank() && !supabaseAnonKey.contains("YOUR_")

    fun hasActiveSession(): Boolean = sessionStore.read() != null

    fun clearSession() = sessionStore.clear()

    private fun persistSession(response: SupabaseAuthResponse): Boolean {
        val access = response.access_token
        val refresh = response.refresh_token
        if (access.isNullOrBlank() || refresh.isNullOrBlank()) return false
        sessionStore.save(access, refresh, response.expires_in ?: 3600L)
        return true
    }

    /** Renova o JWT antes de expirar e serializa renovações concorrentes. */
    suspend fun authorizationHeader(): String = refreshMutex.withLock {
        var session = sessionStore.read()
            ?: throw IllegalStateException("Sessão expirada. Entre novamente na sua conta.")

        if (session.expiresAtMillis <= System.currentTimeMillis() + 60_000L) {
            val refreshResponse = api.refreshSession(
                apiKey = supabaseAnonKey,
                request = SupabaseRefreshRequest(refresh_token = session.refreshToken)
            )
            val refreshed = refreshResponse.body()
            if (!refreshResponse.isSuccessful || refreshed == null || !persistSession(refreshed)) {
                sessionStore.clear()
                throw IllegalStateException("Sua sessão expirou. Entre novamente na sua conta.")
            }
            session = sessionStore.read()
                ?: throw IllegalStateException("Não foi possível restaurar sua sessão.")
        }
        "Bearer ${session.accessToken}"
    }

    suspend fun signUp(
        email: String,
        password: String,
        fullName: String,
        role: String,
        phone: String = "",
        city: String = ""
    ): Result<SupabaseAuthResponse> {
        if (!hasConfiguredKey()) return Result.failure(IllegalStateException("Supabase não configurado."))
        return try {
            val metadata = mutableMapOf("full_name" to fullName, "role" to role)
            if (phone.isNotBlank()) metadata["phone"] = phone
            if (city.isNotBlank()) metadata["city"] = city

            val response = api.signUp(
                apiKey = supabaseAnonKey,
                request = SupabaseSignUpRequest(email = email.trim(), password = password, data = metadata)
            )
            val body = response.body()
            if (!response.isSuccessful || body?.user == null) {
                Result.failure(Exception(response.errorBody()?.string()?.let(::extractErrorMessage) ?: "Não foi possível criar a conta."))
            } else if (!persistSession(body)) {
                // Supabase pode exigir confirmação por e-mail antes de iniciar uma sessão.
                Result.failure(IllegalStateException("Conta criada. Confirme o e-mail e depois entre com sua senha."))
            } else {
                Result.success(body)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Falha no cadastro Supabase", e)
            Result.failure(e)
        }
    }

    suspend fun signIn(email: String, password: String): Result<SupabaseAuthResponse> {
        if (!hasConfiguredKey()) return Result.failure(IllegalStateException("Supabase não configurado."))
        return try {
            val response = api.signIn(
                apiKey = supabaseAnonKey,
                request = SupabaseSignInRequest(email = email.trim(), password = password)
            )
            val body = response.body()
            if (!response.isSuccessful || body?.user == null) {
                Result.failure(Exception(response.errorBody()?.string()?.let(::extractErrorMessage) ?: "E-mail ou senha inválidos."))
            } else if (!persistSession(body)) {
                Result.failure(IllegalStateException("O Supabase não retornou uma sessão válida."))
            } else {
                Result.success(body)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Falha no login Supabase", e)
            Result.failure(e)
        }
    }

    suspend fun fetchProfileById(userId: String): Result<SupabaseProfile?> = try {
        val response = api.getProfileById(supabaseAnonKey, authorizationHeader(), "eq.$userId")
        if (response.isSuccessful) Result.success(response.body()?.firstOrNull())
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao carregar perfil (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun updateProfile(userId: String, updates: Map<String, Any>): Result<Unit> = try {
        val response = api.updateProfile(supabaseAnonKey, authorizationHeader(), "eq.$userId", updates)
        if (response.isSuccessful) Result.success(Unit)
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao atualizar o perfil (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun fetchProfiles(): Result<List<SupabaseProfile>> = try {
        val response = api.getProfiles(supabaseAnonKey, authorizationHeader())
        if (response.isSuccessful) Result.success(response.body().orEmpty())
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao carregar perfis (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun fetchMatches(): Result<List<SupabaseMatch>> = try {
        val response = api.getMatches(supabaseAnonKey, authorizationHeader())
        if (response.isSuccessful) Result.success(response.body().orEmpty())
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao carregar partidas (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun createMatch(match: SupabaseMatch): Result<SupabaseMatch?> = try {
        val response = api.createMatch(supabaseAnonKey, authorizationHeader(), match = match)
        if (response.isSuccessful) Result.success(response.body()?.firstOrNull() ?: match)
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao gravar a partida (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun updateMatchStatus(matchId: String, status: String): Result<Boolean> =
        updateMatch(matchId, mapOf("status" to status))

    suspend fun updateMatch(id: String, updates: Map<String, Any>): Result<Boolean> = try {
        val response = api.updateMatch(supabaseAnonKey, authorizationHeader(), "eq.$id", updates = updates)
        if (!response.isSuccessful) {
            Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao atualizar partida (${response.code()})."))
        } else if (response.body().isNullOrEmpty()) {
            // PostgREST pode responder 204 mesmo quando RLS não permite alterar nenhuma linha.
            Result.failure(IllegalStateException("A partida não foi atualizada. Ela pode não existir ou sua conta não tem permissão."))
        } else {
            Result.success(true)
        }
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun acceptMatchAsReferee(matchId: String): Result<Unit> = try {
        val response = api.acceptMatchAsReferee(
            supabaseAnonKey,
            authorizationHeader(),
            mapOf("p_match_id" to matchId)
        )
        if (response.isSuccessful) Result.success(Unit)
        else Result.failure(Exception(response.errorBody()?.string() ?: "Partida já aceita por outro árbitro ou indisponível (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun fetchMatchEvents(): Result<List<SupabaseMatchEvent>> = try {
        val response = api.getMatchEvents(supabaseAnonKey, authorizationHeader())
        if (response.isSuccessful) Result.success(response.body().orEmpty())
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao carregar ocorrências (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun createMatchEvent(event: SupabaseMatchEvent): Result<Unit> = try {
        val response = api.createMatchEvent(supabaseAnonKey, authorizationHeader(), event = event)
        if (response.isSuccessful) Result.success(Unit)
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao registrar ocorrência (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun fetchMatchMessages(matchId: String): Result<List<SupabaseChatMessage>> = try {
        val response = api.getMatchMessages(supabaseAnonKey, authorizationHeader(), "eq.$matchId")
        if (response.isSuccessful) Result.success(response.body().orEmpty())
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao carregar mensagens (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun createMatchMessage(message: SupabaseChatMessage): Result<Unit> = try {
        val response = api.createMatchMessage(supabaseAnonKey, authorizationHeader(), message = message)
        if (response.isSuccessful) Result.success(Unit)
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao enviar mensagem (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun fetchWallets(): Result<List<SupabaseWallet>> = try {
        val response = api.getWallets(supabaseAnonKey, authorizationHeader())
        if (response.isSuccessful) Result.success(response.body().orEmpty())
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao carregar carteira (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    /** Avaliações visíveis para a sessão (RLS: só participantes da partida). */
    suspend fun fetchReviews(): Result<List<SupabaseReview>> = try {
        val response = api.getReviews(supabaseAnonKey, authorizationHeader())
        if (response.isSuccessful) Result.success(response.body().orEmpty())
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao carregar avaliações (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun fetchReviewsForMatch(matchId: String): Result<List<SupabaseReview>> = try {
        val response = api.getReviews(supabaseAnonKey, authorizationHeader(), matchId = "eq.$matchId")
        if (response.isSuccessful) Result.success(response.body().orEmpty())
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao carregar avaliações (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    /**
     * Grava a avaliação no Supabase (tabela `reviews`, migration 7).
     * Antes da migration 7 o banco responde 42P01 (tabela inexistente) —
     * quem chama mantém a cópia local e avisa o usuário.
     */
    suspend fun createReview(review: SupabaseReview): Result<Unit> = try {
        val response = api.createReview(supabaseAnonKey, authorizationHeader(), review = review)
        if (response.isSuccessful) Result.success(Unit)
        else Result.failure(Exception(response.errorBody()?.string() ?: "Falha ao enviar avaliação (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun criarCobrancaServidor(matchId: String): Result<CriarCobrancaResponse> = try {
        val response = api.criarCobranca(
            apiKey = supabaseAnonKey,
            auth = authorizationHeader(),
            request = CriarCobrancaRequest(matchId = matchId)
        )
        val body = response.body()
        if (response.isSuccessful && body?.success == true) Result.success(body)
        else Result.failure(Exception(body?.error ?: response.errorBody()?.string() ?: "Falha ao gerar PIX (${response.code()})."))
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun extractErrorMessage(rawJson: String): String {
        return try {
            when {
                rawJson.contains("\"error_description\":\"") -> rawJson.substringAfter("\"error_description\":\"").substringBefore("\"")
                rawJson.contains("\"msg\":\"") -> rawJson.substringAfter("\"msg\":\"").substringBefore("\"")
                rawJson.contains("\"message\":\"") -> rawJson.substringAfter("\"message\":\"").substringBefore("\"")
                else -> rawJson
            }
        } catch (_: Exception) {
            rawJson
        }
    }
}
