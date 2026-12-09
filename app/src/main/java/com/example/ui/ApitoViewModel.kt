package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ApitoRepository
import com.example.data.supabase.SupabaseChatMessage
import com.example.data.supabase.SupabaseWallet
import com.example.data.AppDatabase
import com.example.data.MatchEntity
import com.example.data.MatchEventEntity
import com.example.data.ProfileEntity
import com.example.data.ReviewEntity
import com.example.data.TransactionEntity
import com.example.data.abacatepay.AbacateBillingData
import com.example.data.abacatepay.AbacatePayClient
import com.example.util.ApitoSoundManager
import com.example.util.MatchScore
import com.example.util.deriveScore
import com.example.util.friendlyServerError
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class ApitoViewModel(application: Application) : AndroidViewModel(application) {

    private val supabaseClient = com.example.data.supabase.SupabaseClient.getInstance(application)
    private val repository = ApitoRepository(AppDatabase.getDatabase(application), supabaseClient)
    private val abacateClient = AbacatePayClient(supabaseClient)
    private val prefs = application.getSharedPreferences("apito_auth_prefs", Context.MODE_PRIVATE)

    val isCreatingBilling = MutableStateFlow(false)
    val billingErrorMessage = MutableStateFlow<String?>(null)

    val isSyncingSupabase = MutableStateFlow(false)
    val supabaseSyncMessage = MutableStateFlow<String?>(null)

    val authLoading = MutableStateFlow(false)
    val authError = MutableStateFlow<String?>(null)
    // Erros de operações dentro do app (check-in, aceite, súmula, chat...).
    // Separado de authError de propósito: authError alimenta o banner da tela
    // de login, e um erro de operação nunca pode vazar para lá nem sobreviver
    // ao logout. Telas autenticadas exibem operationError localmente.
    val operationError = MutableStateFlow<String?>(null)
    val isAuthenticated = MutableStateFlow(prefs.getString("user_id", null) != null)

    fun clearOperationError() {
        operationError.value = null
    }

    fun clearAuthError() {
        authError.value = null
    }

    fun hasAbacateApiKey(): Boolean = repository.hasSupabaseKey()
    fun hasSupabaseKey(): Boolean = repository.hasSupabaseKey()

    fun login(email: String, pass: String, onSuccess: () -> Unit) {
        if (email.isBlank() || pass.isBlank()) {
            authError.value = "Por favor, preencha todos os campos."
            return
        }
        authLoading.value = true
        authError.value = null
        viewModelScope.launch {
            val result = repository.signIn(email.trim(), pass)
            authLoading.value = false
            result.fold(
                onSuccess = { profile ->
                    prefs.edit()
                        .putString("user_id", profile.id)
                        .putString("user_email", profile.email)
                        .putString("user_role", profile.role)
                        .apply()
                    _currentProfile.value = profile
                    _selectedRole.value = profile.role
                    isAuthenticated.value = true
                    loadTransactions(profile.id)
                    refreshWallet()
                    onSuccess()
                },
                onFailure = { err ->
                    authError.value = err.message ?: "Falha ao entrar. Verifique suas credenciais."
                }
            )
        }
    }

    fun register(
        email: String,
        pass: String,
        fullName: String,
        role: String,
        phone: String = "",
        city: String = "",
        onSuccess: () -> Unit
    ) {
        if (email.isBlank() || pass.isBlank() || fullName.isBlank()) {
            authError.value = "Nome, e-mail e senha são obrigatórios."
            return
        }
        if (pass.length < 6) {
            authError.value = "A senha deve conter no mínimo 6 caracteres."
            return
        }
        authLoading.value = true
        authError.value = null
        viewModelScope.launch {
            val result = repository.signUp(
                email = email.trim(),
                password = pass,
                fullName = fullName.trim(),
                role = role,
                phone = phone.trim(),
                city = city.trim()
            )
            authLoading.value = false
            result.fold(
                onSuccess = { profile ->
                    prefs.edit()
                        .putString("user_id", profile.id)
                        .putString("user_email", profile.email)
                        .putString("user_role", profile.role)
                        .apply()
                    _currentProfile.value = profile
                    _selectedRole.value = profile.role
                    isAuthenticated.value = true
                    loadTransactions(profile.id)
                    refreshWallet()
                    onSuccess()
                },
                onFailure = { err ->
                    authError.value = err.message ?: "Falha ao criar conta. Tente novamente."
                }
            )
        }
    }

    fun logout(onComplete: () -> Unit) {
        supabaseClient.clearSession()
        prefs.edit().clear().apply()
        isAuthenticated.value = false
        // Nenhum erro pode sobreviver ao logout: sem isso, um erro de
        // operação (ex.: check-in recusado) reaparecia como banner na tela
        // de login, que lê authError.
        authError.value = null
        operationError.value = null
        billingErrorMessage.value = null
        supabaseSyncMessage.value = null
        _activeMatch.value = null
        _activeMatchEvents.value = emptyList()
        _activeMatchReviews.value = emptyList()
        _currentProfile.value = null
        _selectedRole.value = "contratante"
        currentIncomingOffer.value = null
        countdownJob?.cancel()
        ApitoSoundManager.stopSound()
        stopTimer()
        _wallet.value = null
        _transactions.value = emptyList()
        _chatMessages.value = emptyMap()
        viewModelScope.launch {
            repository.clearLocalCache()
            onComplete()
        }
    }

    fun syncWithSupabase(onComplete: (Boolean, String) -> Unit = { _, _ -> }) {
        isSyncingSupabase.value = true
        supabaseSyncMessage.value = null
        viewModelScope.launch {
            val res = repository.syncWithSupabase(forceClearLocal = true)
            isSyncingSupabase.value = false
            res.fold(
                onSuccess = { count ->
                    val msg = "Sincronizado! $count registros carregados do Supabase."
                    supabaseSyncMessage.value = msg
                    val savedUserId = prefs.getString("user_id", null)
                    val profile = savedUserId?.let { repository.getProfileDirect(it) }
                    if (profile != null) {
                        _currentProfile.value = profile
                        _selectedRole.value = profile.role
                    }
                    onComplete(true, msg)
                },
                onFailure = { err ->
                    val msg = err.message ?: "Falha ao conectar ao Supabase"
                    supabaseSyncMessage.value = msg
                    onComplete(false, msg)
                }
            )
        }
    }

    // Active User Profile & Role
    private val _currentProfile = MutableStateFlow<ProfileEntity?>(null)
    val currentProfile: StateFlow<ProfileEntity?> = _currentProfile.asStateFlow()

    private val _selectedRole = MutableStateFlow<String>("contratante")
    val selectedRole: StateFlow<String> = _selectedRole.asStateFlow()

    // All Referees
    val referees: StateFlow<List<ProfileEntity>> = repository.allReferees
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // All Matches
    val allMatches: StateFlow<List<MatchEntity>> = repository.allMatches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Open Matches Available in Real-Time
    val openMatches: StateFlow<List<MatchEntity>> = repository.openMatches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Referee Availability Toggle (Uber-like online/offline state)
    // "O árbitro tem que estar disponível para aparecer a partida para ele. Caso não esteja, não irá aparecer."
    val isRefereeAvailable = MutableStateFlow(prefs.getBoolean("referee_is_available", true))

    fun toggleRefereeAvailability(available: Boolean) {
        isRefereeAvailable.value = available
        prefs.edit().putBoolean("referee_is_available", available).apply()
        if (!available) {
            dismissCurrentIncomingOffer()
        } else {
            checkAndTriggerNextIncomingOffer()
        }
    }

    // Incoming Match Offer State for Referees (showing one-by-one with sound)
    val currentIncomingOffer = MutableStateFlow<MatchEntity?>(null)
    val incomingOfferCountdown = MutableStateFlow(30)
    private val dismissedMatchIds = mutableSetOf<String>()
    private val _dismissedRequestIds = MutableStateFlow<Set<String>>(emptySet())
    val dismissedRequestIds: StateFlow<Set<String>> = _dismissedRequestIds.asStateFlow()
    private var countdownJob: Job? = null

    fun checkAndTriggerNextIncomingOffer() {
        if (_selectedRole.value != "arbitro" || !isRefereeAvailable.value) {
            return
        }
        if (currentIncomingOffer.value != null) return

        val candidate = openMatches.value.firstOrNull {
            it.status == "aberta" && it.refereeId.isBlank() && it.id !in dismissedMatchIds
        }

        if (candidate != null) {
            currentIncomingOffer.value = candidate
            incomingOfferCountdown.value = 30
            ApitoSoundManager.startIncomingMatchSound(viewModelScope)

            countdownJob?.cancel()
            countdownJob = viewModelScope.launch {
                for (s in 30 downTo 1) {
                    incomingOfferCountdown.value = s
                    delay(1000)
                }
                // When 30s expired without accepting: dismiss and show next
                dismissCurrentIncomingOffer()
            }
        }
    }

    fun acceptIncomingOffer(onAccepted: (String) -> Unit) {
        val offer = currentIncomingOffer.value ?: return
        val currentRef = _currentProfile.value
        if (currentRef == null || currentRef.role != "arbitro") {
            operationError.value = "Entre em uma conta de árbitro para aceitar esta partida."
            return
        }
        val refId = currentRef.id
        val refName = currentRef.fullName

        countdownJob?.cancel()
        ApitoSoundManager.playAcceptedSound()
        currentIncomingOffer.value = null

        viewModelScope.launch {
            val result = repository.acceptMatchAsReferee(offer.id, refId, refName)
            if (result.isSuccess) {
                repository.syncWithSupabase(forceClearLocal = false)
                onAccepted(offer.id)
            } else {
                operationError.value = friendlyServerError(
                    result.exceptionOrNull()?.message,
                    "Partida indisponível."
                )
            }
        }
    }

    fun dismissCurrentIncomingOffer() {
        countdownJob?.cancel()
        ApitoSoundManager.stopSound()
        val currentId = currentIncomingOffer.value?.id
        if (currentId != null) {
            dismissedMatchIds.add(currentId)
            _dismissedRequestIds.value = _dismissedRequestIds.value + currentId
        }
        currentIncomingOffer.value = null

        // Check if there is another open match in queue (shows one by one)
        viewModelScope.launch {
            delay(1200)
            checkAndTriggerNextIncomingOffer()
        }
    }

    fun publishMatch(
        location: String,
        address: String,
        date: String,
        time: String,
        modality: String,
        price: Double,
        durationHours: Double,
        level: String,
        latitude: Double? = null,
        longitude: Double? = null,
        onSuccess: (MatchEntity) -> Unit,
        onError: (String) -> Unit
    ) {
        val profile = _currentProfile.value
        if (profile == null || profile.role != "contratante") {
            onError("Entre em uma conta de contratante antes de publicar uma partida.")
            return
        }
        val organizerId = profile.id
        val organizerName = profile.fullName

        viewModelScope.launch {
            try {
                val res = repository.createMatch(
                    organizerId = organizerId,
                    organizerName = organizerName,
                    location = location.trim(),
                    address = address.trim(),
                    date = date.trim(),
                    time = time.trim(),
                    modality = modality,
                    price = price,
                    durationHours = durationHours,
                    level = level,
                    latitude = latitude,
                    longitude = longitude
                )
                res.fold(
                    onSuccess = { match ->
                        repository.syncWithSupabase(forceClearLocal = false)
                        onSuccess(match)
                    },
                    onFailure = { err ->
                        onError(err.message ?: "Falha ao criar partida.")
                    }
                )
            } catch (e: Exception) {
                onError(e.message ?: "Falha ao criar partida.")
            }
        }
    }

    // Search & Filter State
    val searchQuery = MutableStateFlow("")
    val selectedModality = MutableStateFlow<String?>(null)
    val selectedEquipment = MutableStateFlow<Set<String>>(emptySet())
    val maxPrice = MutableStateFlow(250f)
    val selectedDateFilter = MutableStateFlow<String?>(null)

    // Filtered Referees
    val filteredReferees: StateFlow<List<ProfileEntity>> = combine(
        referees,
        searchQuery,
        selectedModality,
        selectedEquipment,
        maxPrice
    ) { list, query, modality, equipment, price ->
        list.filter { ref ->
            val matchesQuery = query.isBlank() ||
                    ref.fullName.contains(query, ignoreCase = true) ||
                    ref.city.contains(query, ignoreCase = true)
            val matchesModality = modality == null ||
                    ref.getModalitiesList().any { it.equals(modality, ignoreCase = true) }
            val matchesEquipment = equipment.isEmpty() ||
                    equipment.all { req -> ref.getEquipmentList().any { it.equals(req, ignoreCase = true) } }
            val matchesPrice = ref.hourlyRate > 0.0 && ref.hourlyRate <= price
            matchesQuery && matchesModality && matchesEquipment && matchesPrice
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Wallet Transactions
    private val _transactions = MutableStateFlow<List<TransactionEntity>>(emptyList())
    val transactions: StateFlow<List<TransactionEntity>> = _transactions.asStateFlow()

    // Carteira real do Supabase (balance/pending_balance). Antes a tela
    // mostrava uma mensagem fixa de "financeiro não habilitado" sem ler
    // nada — mas o banco já tinha pending_balance 115.00 para o árbitro
    // da partida de teste de 2026-12-09. Nulo = sem carteira encontrada.
    private val _wallet = MutableStateFlow<SupabaseWallet?>(null)
    val wallet: StateFlow<SupabaseWallet?> = _wallet.asStateFlow()

    private val _walletLoading = MutableStateFlow(false)
    val walletLoading: StateFlow<Boolean> = _walletLoading.asStateFlow()

    fun refreshWallet() {
        val userId = _currentProfile.value?.id ?: return
        viewModelScope.launch {
            _walletLoading.value = true
            repository.getWallet(userId)
                .onSuccess { _wallet.value = it }
                .onFailure { operationError.value = friendlyServerError(it.message, "Não foi possível carregar a carteira.") }
            _walletLoading.value = false
        }
    }

    // Live Match Tracker State
    private val _activeMatch = MutableStateFlow<MatchEntity?>(null)
    val activeMatch: StateFlow<MatchEntity?> = _activeMatch.asStateFlow()

    private val _activeMatchEvents = MutableStateFlow<List<MatchEventEntity>>(emptyList())
    val activeMatchEvents: StateFlow<List<MatchEventEntity>> = _activeMatchEvents.asStateFlow()

    // Avaliações da partida ativa (lidas do Supabase via sync; antes o app
    // nunca as carregava, por isso o feedback do árbitro não aparecia).
    private val _activeMatchReviews = MutableStateFlow<List<ReviewEntity>>(emptyList())
    val activeMatchReviews: StateFlow<List<ReviewEntity>> = _activeMatchReviews.asStateFlow()

    // Placar por partida, derivado dos eventos de gol (Casa x Visitante).
    val matchScores: StateFlow<Map<String, MatchScore>> = repository.allEvents
        .map { events ->
            events.groupBy { it.matchId }
                .mapValues { (_, evs) -> deriveScore(evs) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _matchTimerSeconds = MutableStateFlow(0L)
    val matchTimerSeconds: StateFlow<Long> = _matchTimerSeconds.asStateFlow()

    private val _isTimerRunning = MutableStateFlow(false)
    val isTimerRunning: StateFlow<Boolean> = _isTimerRunning.asStateFlow()

    private val _shareGps = MutableStateFlow(false)
    val shareGps: StateFlow<Boolean> = _shareGps.asStateFlow()

    private var timerJob: Job? = null

    init {
        viewModelScope.launch {
            // Dados demonstrativos não são inseridos no banco de produção.
            // Restore saved session if user already logged in
            val savedUserId = prefs.getString("user_id", null)

            if (savedUserId != null && supabaseClient.hasActiveSession()) {
                // Revalida a identidade e reconstrói o cache a partir do backend.
                // Nunca restaura partidas/dinheiro fictícios guardados por versões antigas.
                val initialSync = repository.syncWithSupabase(forceClearLocal = true)
                val profile = if (initialSync.isSuccess) repository.getProfileDirect(savedUserId) else null
                if (profile != null) {
                    _currentProfile.value = profile
                    _selectedRole.value = profile.role
                    isAuthenticated.value = true
                    loadTransactions(profile.id)
                    refreshWallet()
                } else {
                    if (!supabaseClient.hasActiveSession() || initialSync.isSuccess) {
                        supabaseClient.clearSession()
                        prefs.edit().clear().apply()
                    }
                    authError.value = initialSync.exceptionOrNull()?.message
                        ?: "Não foi possível validar seu perfil no Supabase. Entre novamente."
                    isAuthenticated.value = false
                    _currentProfile.value = null
                }
            } else {
                supabaseClient.clearSession()
                prefs.edit().clear().apply()
                isAuthenticated.value = false
                _currentProfile.value = null
            }

            // Listen to open matches to trigger incoming offers in real-time
            launch {
                repository.openMatches.collect {
                    if (_selectedRole.value == "arbitro" && isRefereeAvailable.value && currentIncomingOffer.value == null) {
                        checkAndTriggerNextIncomingOffer()
                    }
                }
            }

            // Real-time automatic background synchronization loop
            // Silently syncs database changes from Supabase every 5 seconds without requiring user clicks
            while (true) {
                delay(5_000)
                if (!isAuthenticated.value) continue
                try {
                    repository.syncWithSupabase(forceClearLocal = false)
                } catch (e: Exception) {
                    android.util.Log.w("ApitoSync", "Falha de sincronização; mantendo dados locais sem simular sucesso.", e)
                }
            }
        }
    }

    fun switchRole(role: String) {
        val signedInProfile = _currentProfile.value ?: return
        if (signedInProfile.role != role) {
            operationError.value = "O tipo de conta é definido no cadastro. Entre com outra conta para usar o outro perfil."
            return
        }
        _selectedRole.value = signedInProfile.role
    }

    fun setCustomProfile(profile: ProfileEntity) {
        _currentProfile.value = profile
        _selectedRole.value = profile.role
        loadTransactions(profile.id)
        refreshWallet()
    }

    private fun loadTransactions(userId: String) {
        viewModelScope.launch {
            repository.getTransactions(userId).collect {
                _transactions.value = it
            }
        }
    }

    fun updateProfile(updated: ProfileEntity, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val result = repository.updateProfile(updated)
            if (result.isSuccess) {
                _currentProfile.value = updated
                onResult(true, "Perfil sincronizado com o servidor.")
            } else {
                val message = friendlyServerError(
                    result.exceptionOrNull()?.message,
                    "Não foi possível sincronizar o perfil."
                )
                operationError.value = message
                onResult(false, message)
            }
        }
    }

    private val _chatMessages = MutableStateFlow<Map<String, List<SupabaseChatMessage>>>(emptyMap())
    val chatMessages: StateFlow<Map<String, List<SupabaseChatMessage>>> = _chatMessages.asStateFlow()

    fun refreshChatMessages(matchId: String) {
        viewModelScope.launch {
            repository.getChatMessages(matchId).onSuccess { messages ->
                _chatMessages.value = _chatMessages.value + (matchId to messages)
            }.onFailure { error ->
                operationError.value = friendlyServerError(
                    error.message,
                    "Não foi possível atualizar o chat."
                )
            }
        }
    }

    fun sendChatMessage(matchId: String, body: String, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        val userId = _currentProfile.value?.id ?: return onResult(false, "Sessão indisponível.")
        viewModelScope.launch {
            val result = repository.sendChatMessage(matchId, userId, body)
            if (result.isSuccess) {
                refreshChatMessages(matchId)
                onResult(true, "Mensagem enviada.")
            } else {
                onResult(
                    false,
                    friendlyServerError(
                        result.exceptionOrNull()?.message,
                        "Falha ao enviar mensagem."
                    )
                )
            }
        }
    }

    // Dynamic Price Calculation
    fun calculatePrice(
        hourlyRate: Double,
        durationHours: Int,
        isSurge: Boolean = false
    ): Triple<Double, Double, Double> {
        val base = hourlyRate * durationHours
        val surgeMultiplier = if (isSurge) 1.2 else 1.0
        val subtotal = base * surgeMultiplier
        val fee = subtotal * 0.10 // 10% platform fee
        val total = subtotal + fee
        return Triple(total, fee, subtotal)
    }

    // Match Creation / Booking
    fun createBooking(
        referee: ProfileEntity,
        date: String,
        time: String,
        location: String,
        modality: String,
        durationHours: Int,
        paymentMethod: String,
        isSurge: Boolean,
        onSuccess: (String) -> Unit
    ) {
        val contractor = _currentProfile.value ?: return
        val (total, fee, _) = calculatePrice(referee.hourlyRate, durationHours, isSurge)

        val match = MatchEntity(
            contractorId = contractor.id,
            contractorName = contractor.fullName,
            refereeId = referee.id,
            refereeName = referee.fullName,
            date = date,
            time = time,
            location = location,
            modality = modality,
            price = total,
            status = "pendente",
            paymentMethod = paymentMethod,
            contractorCheckin = false,
            refereeCheckin = false,
            duration = durationHours,
            platformFee = fee,
            isSurge = isSurge
        )

        viewModelScope.launch {
            val result = repository.createMatch(match)
            if (result.isSuccess) onSuccess(match.id) else billingErrorMessage.value = result.exceptionOrNull()?.message ?: "Não foi possível publicar a partida."
        }
    }

    // Match Operations. O aceite é atômico no servidor; dispensar é apenas preferência local.
    fun acceptMatch(matchId: String, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        val referee = _currentProfile.value
        if (referee == null || referee.role != "arbitro") {
            onResult(false, "Entre em uma conta de árbitro para aceitar a partida.")
            return
        }
        viewModelScope.launch {
            val result = repository.acceptMatchAsReferee(matchId, referee.id, referee.fullName)
            if (result.isSuccess) {
                _dismissedRequestIds.value = _dismissedRequestIds.value - matchId
                repository.syncWithSupabase(forceClearLocal = false)
                onResult(true, "Partida aceita e vinculada à sua conta.")
            } else {
                onResult(false, result.exceptionOrNull()?.message ?: "Não foi possível aceitar esta partida.")
            }
        }
    }

    fun rejectMatch(matchId: String) {
        dismissedMatchIds.add(matchId)
        _dismissedRequestIds.value = _dismissedRequestIds.value + matchId
        if (currentIncomingOffer.value?.id == matchId) dismissCurrentIncomingOffer()
    }

    fun loadMatchDetail(matchId: String) {
        _activeMatch.value = null
        _activeMatchEvents.value = emptyList()
        _activeMatchReviews.value = emptyList()
        resetTimer()
        viewModelScope.launch {
            repository.getMatch(matchId).collect { match ->
                _activeMatch.value = match
                syncTimerWithMatch(match)
            }
        }
        viewModelScope.launch {
            repository.getMatchEvents(matchId).collect { events ->
                _activeMatchEvents.value = events
            }
        }
        viewModelScope.launch {
            repository.getReviewsForMatch(matchId).collect { reviews ->
                _activeMatchReviews.value = reviews
            }
        }
    }

    /**
     * Alinha o cronômetro com o servidor.
     *
     * Causa raiz do cronômetro 00:00 na validação ao vivo de 2026-12-09:
     * o timer era só memória local e só rodava no aparelho que apertou
     * "Iniciar Partida" — o contratante via 00:00 para sempre, e ao
     * finalizar nada registrava a duração. Agora o início/fim vêm de
     * matches.started_at/finished_at (migration 7): em andamento, o
     * cronômetro parte do tempo já decorrido; finalizada, mostra a
     * duração total. Sem timestamps (partidas antigas ou migration 7
     * ainda não aplicada), o timer fica em 00:00 e a tela diz que a
     * duração não foi registrada — em vez de fingir um valor.
     */
    private fun syncTimerWithMatch(match: MatchEntity?) {
        if (match == null) return
        when (match.status) {
            "em_andamento" -> {
                val started = match.startedAtMillis
                if (started != null) {
                    _matchTimerSeconds.value =
                        ((System.currentTimeMillis() - started) / 1000).coerceAtLeast(0)
                    startTimer()
                }
            }
            "finalizada" -> {
                val started = match.startedAtMillis
                val finished = match.finishedAtMillis
                if (started != null && finished != null) {
                    _matchTimerSeconds.value =
                        ((finished - started) / 1000).coerceAtLeast(0)
                }
                stopTimer()
            }
        }
    }

    fun toggleContractorCheckin(matchId: String) {
        val current = _activeMatch.value ?: return
        val newCheckin = !current.contractorCheckin
        viewModelScope.launch {
            val result = repository.setContractorCheckin(matchId, newCheckin)
            if (result.isSuccess) _activeMatch.value = current.copy(contractorCheckin = newCheckin) else operationError.value = friendlyServerError(
                result.exceptionOrNull()?.message,
                "Não foi possível confirmar o check-in. Tente novamente."
            )
        }
    }

    fun toggleRefereeCheckin(matchId: String) {
        val current = _activeMatch.value ?: return
        val newCheckin = !current.refereeCheckin
        viewModelScope.launch {
            val result = repository.setRefereeCheckin(matchId, newCheckin)
            if (result.isSuccess) _activeMatch.value = current.copy(refereeCheckin = newCheckin) else operationError.value = friendlyServerError(
                result.exceptionOrNull()?.message,
                "Não foi possível confirmar o check-in. Tente novamente."
            )
        }
    }

    fun updateMatchStatus(matchId: String, newStatus: String, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.updateMatchStatus(matchId, newStatus)
            if (result.isFailure) {
                operationError.value = friendlyServerError(
                    result.exceptionOrNull()?.message,
                    "Não foi possível atualizar a partida."
                )
                onResult(false)
                return@launch
            }
            _activeMatch.value = _activeMatch.value?.copy(
                status = newStatus,
                startedAtMillis = if (newStatus == "em_andamento") System.currentTimeMillis() else _activeMatch.value?.startedAtMillis,
                finishedAtMillis = if (newStatus == "finalizada") System.currentTimeMillis() else _activeMatch.value?.finishedAtMillis
            )
            syncTimerWithMatch(_activeMatch.value)
            if (newStatus == "cancelada") stopTimer()
            onResult(true)
        }
    }

    fun deleteMatch(matchId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteMatch(matchId)
            onDone()
        }
    }

    fun toggleGpsSharing() {
        _shareGps.value = !_shareGps.value
    }

    // Stopwatch / Cronômetro
    fun startTimer() {
        if (_isTimerRunning.value) return
        _isTimerRunning.value = true
        timerJob = viewModelScope.launch {
            while (_isTimerRunning.value) {
                delay(1000)
                _matchTimerSeconds.value += 1
            }
        }
    }

    fun stopTimer() {
        _isTimerRunning.value = false
        timerJob?.cancel()
    }

    fun resetTimer() {
        _matchTimerSeconds.value = 0
        _isTimerRunning.value = false
        timerJob?.cancel()
    }

    // Log occurrence event during match
    fun addMatchEvent(matchId: String, type: String, minute: Int, description: String, team: String? = null) {
        viewModelScope.launch {
            val userId = _currentProfile.value?.id ?: return@launch
            val result = repository.addMatchEvent(matchId, type, minute, description, userId, team)
            if (result.isFailure) operationError.value = friendlyServerError(
                result.exceptionOrNull()?.message,
                "Não foi possível registrar a ocorrência."
            )
        }
    }

    // Post-Match Review. onDone(true) = avaliação visível para o outro
    // participante; onDone(false) = só salva neste aparelho (tabela
    // `reviews` ainda não existe no banco — falta aplicar a migration 7).
    fun submitReview(
        matchId: String,
        targetId: String,
        rating: Float,
        punctuality: Float,
        professionalism: Float,
        comment: String,
        onDone: (Boolean) -> Unit
    ) {
        val user = _currentProfile.value ?: return
        viewModelScope.launch {
            val result = repository.addReview(
                matchId = matchId,
                reviewerId = user.id,
                reviewerName = user.fullName,
                targetId = targetId,
                rating = rating,
                punctuality = punctuality,
                professionalism = professionalism,
                comment = comment
            )
            if (result.isFailure) {
                operationError.value = friendlyServerError(
                    result.exceptionOrNull()?.message,
                    "Avaliação salva neste aparelho; ainda não sincronizada com o outro participante."
                )
            }
            onDone(result.isSuccess)
        }
    }

    fun getReviews(targetId: String) = repository.getReviews(targetId)

    // Wallet actions
    fun withdrawFunds(amount: Double, pixKey: String, onDone: (Boolean) -> Unit) {
        val user = _currentProfile.value ?: return
        viewModelScope.launch {
            val result = repository.withdrawFunds(user.id, amount, pixKey)
            if (result.isSuccess) loadTransactions(user.id)
            onDone(result.isSuccess)
        }
    }

    // AbacatePay Gateway Integration
    fun createAbacatePayBilling(
        matchId: String,
        onResult: (AbacateBillingData?) -> Unit = {}
    ) {
        val match = allMatches.value.firstOrNull { it.id == matchId } ?: return
        if (_currentProfile.value?.role != "contratante") {
            billingErrorMessage.value = "Somente a conta contratante pode gerar a cobrança desta partida."
            onResult(null)
            return
        }
        isCreatingBilling.value = true
        billingErrorMessage.value = null

        viewModelScope.launch {
            val result = abacateClient.createBilling(
                matchId = matchId,
                amountReais = match.price
            )

            isCreatingBilling.value = false
            result.fold(
                onSuccess = { billing ->
                    repository.updateMatchBilling(
                        matchId = matchId,
                        billingId = billing.id,
                        // PIX transparente não tem URL de checkout: o pagamento é
                        // pelo QR code (brCode). AbacateBillingData nem possui
                        // campo `url` — `billing.url` não compilava (erro latente
                        // desde o commit inicial do projeto corrigido).
                        billingUrl = null,
                        status = billing.status ?: "PENDING",
                        brCode = billing.brCode,
                        brCodeBase64 = billing.brCodeBase64,
                        expiresAt = billing.expiresAt
                    )
                    onResult(billing)
                },
                onFailure = { err ->
                    billingErrorMessage.value = err.message
                    onResult(null)
                }
            )
        }
    }

    fun checkAbacateBillingStatus(
        matchId: String,
        billingId: String,
        onStatus: (String) -> Unit
    ) {
        viewModelScope.launch {
            val result = abacateClient.checkBillingStatus(matchId)
            result.onSuccess { status ->
                repository.syncWithSupabase(forceClearLocal = false)
                onStatus(status)
            }
        }
    }

    // Bulk League Matches Import.
    // Suspend: aguarda o INSERT de cada partida e conta somente o resultado
    // real. Antes a função lançava uma coroutine e retornava (0, 0) na hora,
    // e o `created++` era incondicional — a tela exibia "Escalação Concluída
    // com Sucesso!" mesmo quando nenhum INSERT tinha acontecido (foi o que
    // ocorreu no teste do preview em 2026-12-09: 4 jogos "criados", 0 no
    // painel). Quem chama deve rodar num escopo de coroutine.
    suspend fun importLeagueMatches(csvText: String): Pair<Int, Int> {
        val contractor = _currentProfile.value ?: return Pair(0, 0)
        val allRefs = referees.value
        if (allRefs.isEmpty()) return Pair(0, 0)

        var created = 0
        var failed = 0

        val lines = csvText.trim().split("\n")
        for (line in lines) {
            if (line.isBlank() || line.startsWith("#") || line.startsWith("Data")) continue
            val parts = line.split(",").map { it.trim() }
            if (parts.size >= 4) {
                val date = parts[0]
                val time = parts[1]
                val location = parts[2]
                val modalityRaw = parts[3].lowercase()

                val modality = when {
                    modalityRaw.contains("futsal") -> "futsal"
                    modalityRaw.contains("society") -> "society"
                    modalityRaw.contains("7") -> "futebol_7"
                    else -> "futebol"
                }

                // Smart auto-match referee by modality
                val matchedRef = allRefs.firstOrNull { ref ->
                    ref.getModalitiesList().any { it.equals(modality, ignoreCase = true) }
                } ?: allRefs.first()

                val match = MatchEntity(
                    contractorId = contractor.id,
                    contractorName = contractor.fullName,
                    refereeId = matchedRef.id,
                    refereeName = matchedRef.fullName,
                    date = date,
                    time = time,
                    location = location,
                    modality = modality,
                    price = matchedRef.hourlyRate,
                    status = "pendente",
                    paymentMethod = "saldo",
                    duration = 1,
                    platformFee = matchedRef.hourlyRate * 0.1
                )
                // A modalidade é normalizada em ApitoRepository.createMatch
                // (canonicalMatchModality) e a duração vai como inteiro.
                val result = repository.createMatch(match)
                if (result.isSuccess) created++ else failed++
            } else {
                failed++
            }
        }
        return Pair(created, failed)
    }
}
