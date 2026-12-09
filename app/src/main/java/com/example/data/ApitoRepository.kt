package com.example.data

import com.example.data.supabase.SupabaseClient
import com.example.data.supabase.SupabaseChatMessage
import com.example.data.supabase.SupabaseMatch
import com.example.data.supabase.SupabaseMatchEvent
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Normaliza a modalidade para os valores que o banco aceita na coluna
 * `matches.modality`.
 *
 * Causa raiz do erro 22P02 ao criar partida (preview AI Studio, 2026-12-09):
 * o formulário enviava o rótulo de exibição ("Society 7") e o caminho de
 * Ligas enviava minúsculas ("society"). O único valor comprovado no banco
 * é "Futebol" (payload do teste sandbox de 2026-12-08, que passou); se a
 * coluna for ENUM, os valores são os nomes de exibição com inicial
 * maiúscula — "society" minúsculo também é rejeitado com 22P02. Por isso
 * normalizamos para "Futebol" / "Futsal" / "Society", que valem tanto para
 * coluna TEXT quanto para ENUM com esses valores.
 */
fun canonicalMatchModality(raw: String): String {
    val v = raw.trim().lowercase()
    return when {
        v.contains("futsal") -> "Futsal"
        v.contains("society") || v.contains("7") -> "Society"
        else -> "Futebol"
    }
}

/** Monta o payload remoto da partida. Ponto único de escrita em `matches`. */
internal fun MatchEntity.toSupabaseMatch(): SupabaseMatch {
    val dateParts = date.split("/")
    val isoDate = if (dateParts.size == 3) "${dateParts[2]}-${dateParts[1]}-${dateParts[0]}" else date
    val formattedTime = if (time.length == 5) "$time:00" else time
    return SupabaseMatch(
        id = id,
        contractor_id = contractorId,
        contractor_name = contractorName,
        referee_id = null,
        location = location,
        address = address,
        latitude = latitude,
        longitude = longitude,
        // Modalidade normalizada (ver canonicalMatchModality): "Society 7"
        // cru quebrava o INSERT com 22P02.
        modality = canonicalMatchModality(modality),
        price = price,
        status = "awaiting_payment",
        // Duração como inteiro (MatchEntity.duration já é Int). Enviar 1.0
        // (Double) quebra o INSERT com 22P02 se a coluna for INTEGER.
        duration = duration,
        date = "$isoDate $formattedTime",
        level = "Amador",
        contractor_checkin = null,
        referee_checkin = null
    )
}

/** ISO 8601 do PostgREST ("2026-12-09T16:10:43+00:00" ou "...Z") -> millis. Nulo se inválido. */
internal fun parseIsoToMillis(iso: String?): Long? {
    if (iso.isNullOrBlank()) return null
    return try {
        java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli()
    } catch (_: Exception) {
        try {
            java.time.Instant.parse(iso).toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }
}

internal fun nowIso(): String = java.time.Instant.now().toString()

class ApitoRepository(private val db: AppDatabase, private val supabaseClient: SupabaseClient) {

    fun hasSupabaseKey(): Boolean = supabaseClient.hasConfiguredKey()

    val allReferees: Flow<List<ProfileEntity>> = db.profileDao().getAllReferees()
    val allMatches: Flow<List<MatchEntity>> = db.matchDao().getAllMatches()
    val openMatches: Flow<List<MatchEntity>> = db.matchDao().getOpenMatches()

    fun getMatchesByContractor(id: String): Flow<List<MatchEntity>> =
        db.matchDao().getMatchesByContractor(id)

    fun getMatchesByReferee(id: String): Flow<List<MatchEntity>> =
        db.matchDao().getMatchesByReferee(id)

    fun getMatch(id: String): Flow<MatchEntity?> = db.matchDao().getMatchById(id)

    suspend fun getMatchDirect(id: String): MatchEntity? = db.matchDao().getMatchDirect(id)

    fun getProfile(id: String): Flow<ProfileEntity?> = db.profileDao().getProfileById(id)

    suspend fun getProfileDirect(id: String): ProfileEntity? = db.profileDao().getProfileDirect(id)

    suspend fun getFirstProfileByRole(role: String): ProfileEntity? =
        db.profileDao().getFirstProfileByRole(role)

    fun getMatchEvents(matchId: String): Flow<List<MatchEventEntity>> =
        db.matchEventDao().getEventsByMatch(matchId)

    val allEvents: Flow<List<MatchEventEntity>> = db.matchEventDao().getAllEvents()

    fun getReviews(targetId: String): Flow<List<ReviewEntity>> =
        db.reviewDao().getReviewsForTarget(targetId)

    fun getReviewsForMatch(matchId: String): Flow<List<ReviewEntity>> =
        db.reviewDao().getReviewsForMatch(matchId)

    fun getTransactions(userId: String): Flow<List<TransactionEntity>> =
        db.transactionDao().getTransactionsByUser(userId)

    suspend fun insertProfile(profile: ProfileEntity) {
        db.profileDao().insertProfile(profile)
    }

    /** Remove dados locais vinculados à sessão ao sair da conta; o backend é a fonte de verdade. */
    suspend fun clearLocalCache() {
        db.matchDao().clearMatches()
        db.profileDao().clearProfiles()
        db.matchEventDao().clearAllEvents()
        db.reviewDao().clearReviews()
        db.transactionDao().clearTransactions()
    }

    suspend fun updateProfile(profile: ProfileEntity): Result<Unit> {
        val remote = supabaseClient.updateProfile(profile.id, mapOf(
            "full_name" to profile.fullName,
            "phone" to profile.phone,
            "city" to profile.city,
            "bio" to profile.bio,
            "modalities" to profile.modalities,
            "equipment" to profile.equipment,
            "hourly_rate" to profile.hourlyRate,
            "availability" to profile.availability,
            "contractor_type" to profile.contractorType
        ))
        if (remote.isFailure) return Result.failure(remote.exceptionOrNull()!!)
        db.profileDao().updateProfile(profile)
        return Result.success(Unit)
    }

    suspend fun createMatch(match: MatchEntity): Result<MatchEntity> {
        if (!supabaseClient.hasActiveSession()) {
            return Result.failure(IllegalStateException("Entre na sua conta para publicar uma partida."))
        }
        val sm = match.toSupabaseMatch()
        val remote = supabaseClient.createMatch(sm)
        if (remote.isFailure) return Result.failure(remote.exceptionOrNull()!!)
        db.matchDao().insertMatch(match.copy(refereeId = "", status = "awaiting_payment"))
        // Não lança débito local: a cobrança só existe depois de criada no gateway.
        return Result.success(match.copy(refereeId = "", status = "awaiting_payment"))
    }

    suspend fun updateMatchStatus(matchId: String, status: String): Result<Unit> {
        val remote = supabaseClient.updateMatchStatus(matchId, status)
        if (remote.isFailure) return Result.failure(remote.exceptionOrNull()!!)
        val nowMillis = System.currentTimeMillis()
        db.matchDao().updateMatchStatus(matchId, status)
        if (status == "em_andamento") {
            db.matchDao().updateMatchStartedAt(matchId, nowMillis)
        } else if (status == "finalizada") {
            db.matchDao().updateMatchFinishedAt(matchId, nowMillis)
        }
        // Registra início/fim no servidor para o cronômetro persistir entre
        // aparelhos (antes o timer era só memória local e zerava). Best-effort:
        // antes da migration 7 o banco não tem as colunas (e o guardião de
        // UPDATE as rejeitaria) — a falha aqui NÃO pode quebrar a mudança
        // de status, que já foi confirmada acima.
        try {
            if (status == "em_andamento") {
                supabaseClient.updateMatch(matchId, mapOf("started_at" to nowIso()))
            } else if (status == "finalizada") {
                supabaseClient.updateMatch(matchId, mapOf("finished_at" to nowIso()))
            }
        } catch (_: Exception) {
            // Ignorado de propósito: duração fica só local até a migration 7.
        }
        // A conclusão da partida não é prova de repasse. Não creditar carteira localmente.
        return Result.success(Unit)
    }

    suspend fun syncWithSupabase(forceClearLocal: Boolean = false): Result<Int> {
        if (!supabaseClient.hasActiveSession()) {
            return Result.failure(IllegalStateException("Sessão não autenticada. Entre novamente."))
        }
        return try {
            val profiles = supabaseClient.fetchProfiles().getOrThrow()
            val matches = supabaseClient.fetchMatches().getOrThrow()
            val events = supabaseClient.fetchMatchEvents().getOrThrow()
            var synced = 0

            if (forceClearLocal) {
                // Room é somente cache. Limpa todos os dados legados/demo antes de
                // reidratar a visão remota permitida para a sessão atual.
                db.matchDao().clearMatches()
                db.profileDao().clearProfiles()
                db.matchEventDao().clearAllEvents()
                db.reviewDao().clearReviews()
                db.transactionDao().clearTransactions()
            }
            if (profiles.isNotEmpty()) {
                val entities = profiles.map { sp ->
                    val rawRole = (sp.role ?: sp.user_type ?: "").lowercase()
                    val organizer = rawRole in listOf("organizer", "contratante", "admin", "contractor")
                    ProfileEntity(
                        id = sp.id,
                        fullName = sp.full_name ?: "Usuário",
                        email = "",
                        avatarUrl = sp.avatar_url ?: "",
                        role = if (organizer) "contratante" else "arbitro",
                        city = sp.city ?: "",
                        // O telefone vinha sempre vazio: a API não pedia a
                        // coluna `phone` e o sync ignorava o valor remoto.
                        // Prefere o telefone do backend; mantém o local só
                        // como fallback.
                        phone = sp.phone?.takeIf { it.isNotBlank() }
                            ?: db.profileDao().getProfileDirect(sp.id)?.phone ?: "",
                        bio = sp.bio ?: "",
                        modalities = sp.modalities ?: "",
                        equipment = sp.equipment ?: "",
                        hourlyRate = sp.hourly_rate ?: 0.0,
                        level = sp.level ?: "bronze",
                        gamesCount = sp.matches_completed ?: 0,
                        ratingAvg = sp.rating ?: 0.0,
                        isVerified = false,
                        availability = sp.availability ?: "",
                        certifications = sp.certifications ?: "",
                        contractorType = sp.contractor_type ?: if (organizer) "Organizador" else "Amador"
                    )
                }
                db.profileDao().insertProfiles(entities)
                synced += entities.size
            }

            val remoteProfiles = profiles.associateBy { it.id }
            val matchEntities = matches.mapNotNull { sm ->
                val id = sm.id ?: return@mapNotNull null
                val contractor = remoteProfiles[sm.contractor_id]
                val referee = remoteProfiles[sm.referee_id]
                val dateVal = sm.date.orEmpty()
                val dateStr = dateVal.substringBefore('T').substringBefore(' ').ifBlank { "" }
                val timeStr = when {
                    dateVal.contains('T') -> dateVal.substringAfter('T').take(5)
                    dateVal.contains(' ') -> dateVal.substringAfter(' ').take(5)
                    else -> ""
                }
                MatchEntity(
                    id = id,
                    contractorId = sm.contractor_id.orEmpty(),
                    contractorName = contractor?.full_name ?: sm.contractor_name ?: "Contratante",
                    refereeId = sm.referee_id.orEmpty(),
                    refereeName = referee?.full_name ?: if (sm.referee_id.isNullOrBlank()) "Aguardando Árbitro" else "Árbitro",
                    date = dateStr,
                    time = timeStr,
                    location = sm.location ?: "",
                    address = sm.address ?: "",
                    latitude = sm.latitude,
                    longitude = sm.longitude,
                    modality = sm.modality ?: "society",
                    price = sm.price ?: 0.0,
                    status = sm.status ?: "aberta",
                    paymentMethod = "pix",
                    contractorCheckin = sm.contractor_checkin ?: false,
                    refereeCheckin = sm.referee_checkin ?: false,
                    duration = sm.duration?.toInt()?.coerceAtLeast(1) ?: 1,
                    platformFee = 0.0,
                    isSurge = false,
                    abacateBillingId = sm.abacate_billing_id,
                    abacateBillingUrl = sm.abacate_billing_url,
                    abacateStatus = sm.abacate_status,
                    pixBrCode = sm.pix_br_code,
                    pixBrCodeBase64 = sm.pix_br_code_base64,
                    billingExpiresAt = sm.billing_expires_at,
                    // Início/fim reais (migration 7): sem eles o cronômetro
                    // era só memória local e a partida finalizada ficava 00:00.
                    startedAtMillis = parseIsoToMillis(sm.started_at),
                    finishedAtMillis = parseIsoToMillis(sm.finished_at)
                )
            }
            if (matchEntities.isNotEmpty()) {
                db.matchDao().insertMatches(matchEntities)
                synced += matchEntities.size
            }

            val eventsByMatch = events.groupBy { it.match_id }
            for ((matchId, remoteEvents) in eventsByMatch) {
                val localEvents = remoteEvents.mapNotNull { ev ->
                    val eventId = ev.id ?: return@mapNotNull null
                    MatchEventEntity(
                        id = eventId,
                        matchId = ev.match_id,
                        type = ev.type,
                        minute = ev.minute,
                        description = ev.description,
                        // Time do gol (migration 7): sem ele não dá para
                        // derivar o placar Casa x Visitante.
                        team = ev.team
                    )
                }
                if (localEvents.isNotEmpty()) {
                    db.matchEventDao().clearEventsForMatch(matchId)
                    db.matchEventDao().insertEvents(localEvents)
                    synced += localEvents.size
                }
            }

            // Avaliações do Supabase (tabela `reviews`, migration 7). Antes
            // o sync nem buscava avaliações — o feedback do árbitro ficava
            // só no aparelho dele e nunca aparecia para o contratante.
            // Antes da migration 7 a tabela não existe: o fetch falha e o
            // sync continua (avaliações seguem só locais até lá).
            try {
                val remoteReviews = supabaseClient.fetchReviews().getOrThrow()
                val reviewEntities = remoteReviews.mapNotNull { sr ->
                    val reviewId = sr.id ?: return@mapNotNull null
                    ReviewEntity(
                        id = reviewId,
                        matchId = sr.match_id.orEmpty(),
                        reviewerId = sr.reviewer_id.orEmpty(),
                        // A tabela `reviews` não guarda o nome: resolve pelo
                        // perfil já sincronizado nesta mesma rodada.
                        reviewerName = remoteProfiles[sr.reviewer_id]?.full_name ?: "Participante",
                        targetId = sr.target_id.orEmpty(),
                        rating = sr.rating ?: 0f,
                        punctuality = sr.punctuality ?: 0f,
                        professionalism = sr.professionalism ?: 0f,
                        comment = sr.comment.orEmpty()
                    )
                }
                if (reviewEntities.isNotEmpty()) {
                    // A cópia remota é a fonte de verdade: remove as locais
                    // daquelas partidas antes de inserir (evita duplicatas
                    // com id local diferente do id do servidor).
                    reviewEntities.map { it.matchId }.distinct().forEach { mid ->
                        db.reviewDao().clearReviewsForMatch(mid)
                    }
                    db.reviewDao().insertReviews(reviewEntities)
                    synced += reviewEntities.size
                }
            } catch (_: Exception) {
                // Tabela `reviews` ainda não criada (migration 7 pendente).
            }
            Result.success(synced)
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    suspend fun signUp(
        email: String,
        password: String,
        fullName: String,
        role: String,
        phone: String = "",
        city: String = ""
    ): Result<ProfileEntity> {
        val authResult = supabaseClient.signUp(
            email = email,
            password = password,
            fullName = fullName,
            role = if (role == "contratante") "organizer" else "arbitro",
            phone = phone,
            city = city
        )
        return authResult.fold(
            onSuccess = { resp ->
                val userId = resp.user?.id
                    ?: return@fold Result.failure(IllegalStateException("Supabase não retornou o identificador da conta."))
                val syncResult = syncWithSupabase(forceClearLocal = true)
                if (syncResult.isFailure) {
                    Result.failure(syncResult.exceptionOrNull() ?: IllegalStateException("Não foi possível sincronizar a conta recém-criada."))
                } else {
                    val syncedProfile = db.profileDao().getProfileDirect(userId)
                        ?: return@fold Result.failure(IllegalStateException("Conta criada, mas o perfil não foi encontrado no backend. Confira a migration do Supabase."))
                    Result.success(syncedProfile)
                }
            },
            onFailure = { err ->
                Result.failure(err)
            }
        )
    }

    suspend fun signIn(email: String, password: String): Result<ProfileEntity> {
        val authResult = supabaseClient.signIn(email = email, password = password)
        return authResult.fold(
            onSuccess = { resp ->
                val userId = resp.user?.id ?: ""
                val remoteProfileRes = supabaseClient.fetchProfileById(userId)
                val sp = remoteProfileRes.getOrElse { return@fold Result.failure(it) }
                    ?: return@fold Result.failure(IllegalStateException("Perfil da conta não encontrado no Supabase. Aplique a migration de perfis e tente novamente."))
                val rawRole = (sp.role ?: sp.user_type ?: "").trim().lowercase()
                if (rawRole !in listOf("organizer", "contratante", "contractor", "arbitro", "referee")) {
                    return@fold Result.failure(IllegalStateException("Papel da conta inválido no banco. Procure o suporte."))
                }
                val syncResult = syncWithSupabase(forceClearLocal = true)
                if (syncResult.isFailure) {
                    Result.failure(syncResult.exceptionOrNull() ?: IllegalStateException("Não foi possível sincronizar a conta."))
                } else {
                    val syncedProfile = db.profileDao().getProfileDirect(userId)
                        ?: return@fold Result.failure(IllegalStateException("Não foi possível recuperar o perfil remoto desta conta."))
                    Result.success(syncedProfile)
                }
            },
            onFailure = { err ->
                Result.failure(err)
            }
        )
    }

    suspend fun createMatch(
        organizerId: String,
        organizerName: String,
        location: String,
        address: String,
        date: String,
        time: String,
        modality: String,
        price: Double,
        durationHours: Double = 1.0,
        level: String = "Amador",
        latitude: Double? = null,
        longitude: Double? = null
    ): Result<MatchEntity> {
        if (organizerId.isBlank() || !price.isFinite() || price < 1.0) {
            return Result.failure(IllegalArgumentException("Contratante ou valor da partida inválido."))
        }
        val match = MatchEntity(
            id = UUID.randomUUID().toString(),
            contractorId = organizerId,
            contractorName = organizerName,
            refereeId = "",
            refereeName = "Aguardando Árbitro",
            date = date,
            time = time,
            location = location,
            address = address,
            latitude = latitude,
            longitude = longitude,
            modality = modality,
            price = price,
            status = "awaiting_payment",
            paymentMethod = "pix",
            contractorCheckin = false,
            refereeCheckin = false,
            duration = durationHours.toInt().coerceAtLeast(1),
            platformFee = 0.0,
            isSurge = false
        )
        return createMatch(match)
    }

    suspend fun acceptMatchAsReferee(matchId: String, refereeId: String, refereeName: String): Result<Unit> {
        val remote = supabaseClient.acceptMatchAsReferee(matchId)
        if (remote.isFailure) return Result.failure(remote.exceptionOrNull()!!)
        db.matchDao().assignReferee(id = matchId, refereeId = refereeId, refereeName = refereeName, status = "aceita")
        return Result.success(Unit)
    }

    suspend fun updateMatchBilling(
        matchId: String,
        billingId: String?,
        billingUrl: String?,
        status: String?,
        brCode: String? = null,
        brCodeBase64: String? = null,
        expiresAt: String? = null
    ) {
        db.matchDao().updateMatchBilling(matchId, billingId, billingUrl, status, brCode, brCodeBase64, expiresAt)
    }

    suspend fun deleteMatch(matchId: String) {
        val remote = supabaseClient.updateMatch(matchId, mapOf("status" to "cancelada"))
        remote.getOrThrow()
        db.matchDao().updateMatchStatus(matchId, "cancelada")
    }

    suspend fun setContractorCheckin(matchId: String, checkin: Boolean): Result<Unit> {
        val remote = supabaseClient.updateMatch(matchId, mapOf("contractor_checkin" to checkin))
        if (remote.isFailure) return Result.failure(remote.exceptionOrNull()!!)
        db.matchDao().updateContractorCheckin(matchId, checkin)
        return Result.success(Unit)
    }

    suspend fun setRefereeCheckin(matchId: String, checkin: Boolean): Result<Unit> {
        val remote = supabaseClient.updateMatch(matchId, mapOf("referee_checkin" to checkin))
        if (remote.isFailure) return Result.failure(remote.exceptionOrNull()!!)
        db.matchDao().updateRefereeCheckin(matchId, checkin)
        return Result.success(Unit)
    }

    suspend fun getChatMessages(matchId: String): Result<List<SupabaseChatMessage>> =
        supabaseClient.fetchMatchMessages(matchId)

    suspend fun sendChatMessage(matchId: String, userId: String, body: String): Result<Unit> {
        val trimmed = body.trim()
        if (trimmed.isEmpty() || trimmed.length > 2000) {
            return Result.failure(IllegalArgumentException("A mensagem deve ter entre 1 e 2.000 caracteres."))
        }
        return supabaseClient.createMatchMessage(
            SupabaseChatMessage(match_id = matchId, sender_id = userId, body = trimmed)
        )
    }

    suspend fun addMatchEvent(
        matchId: String,
        type: String,
        minute: Int,
        description: String,
        userId: String,
        team: String? = null
    ): Result<Unit> {
        val event = SupabaseMatchEvent(
            match_id = matchId,
            user_id = userId,
            type = type,
            minute = minute,
            description = description,
            team = team
        )
        var remote = supabaseClient.createMatchEvent(event)
        if (remote.isFailure && team != null) {
            // A coluna `team` só existe após a migration 7. Se o banco
            // ainda não a tem, o INSERT com team falha — tenta de novo sem
            // o time em vez de perder a ocorrência. O placar fica sem
            // atribuição de time (gol conta para a Casa) até a migration.
            remote = supabaseClient.createMatchEvent(event.copy(team = null))
        }
        if (remote.isFailure) return Result.failure(remote.exceptionOrNull()!!)
        db.matchEventDao().insertEvent(
            MatchEventEntity(matchId = matchId, type = type, minute = minute, description = description, team = team)
        )
        return Result.success(Unit)
    }

    /**
     * Grava a avaliação no Supabase (tabela `reviews`, migration 7) e
     * mantém a cópia local. Antes o método só inseria no Room — o feedback
     * do árbitro ficava no aparelho dele e nunca chegava ao contratante
     * (foi o que ocorreu no teste ao vivo de 2026-12-09).
     *
     * Retorna failure quando a escrita remota falha (ex.: tabela ainda
     * não criada porque a migration 7 não foi aplicada) — a cópia local
     * já foi salva, e quem chama avisa o usuário com honestidade.
     */
    suspend fun addReview(
        matchId: String,
        reviewerId: String,
        reviewerName: String,
        targetId: String,
        rating: Float,
        punctuality: Float,
        professionalism: Float,
        comment: String
    ): Result<Unit> {
        val remote = supabaseClient.createReview(
            com.example.data.supabase.SupabaseReview(
                match_id = matchId,
                reviewer_id = reviewerId,
                target_id = targetId,
                rating = rating,
                punctuality = punctuality,
                professionalism = professionalism,
                comment = comment
            )
        )
        db.reviewDao().insertReview(
            ReviewEntity(
                matchId = matchId,
                reviewerId = reviewerId,
                reviewerName = reviewerName,
                targetId = targetId,
                rating = rating,
                punctuality = punctuality,
                professionalism = professionalism,
                comment = comment
            )
        )
        return remote
    }

    /** Carteira real do Supabase (balance/pending_balance). RLS só devolve a própria. */
    suspend fun getWallet(userId: String): Result<com.example.data.supabase.SupabaseWallet?> {
        return supabaseClient.fetchWallets().map { wallets ->
            wallets.firstOrNull { it.user_id == userId }
        }
    }

    suspend fun withdrawFunds(userId: String, amount: Double, pixKey: String): Result<Unit> {
        return Result.failure(UnsupportedOperationException(
            "Saques ainda não estão integrados a um serviço de repasse. Nenhum valor foi movimentado."
        ))
    }

    /** Sincroniza apenas dados reais do Supabase. Não cria contas ou partidas de demonstração. */
    suspend fun ensureSeedData(): Result<Int> = syncWithSupabase(forceClearLocal = false)
}
