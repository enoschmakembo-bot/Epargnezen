package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BudgetAlertItem
import com.example.data.CategoryBreakdown
import com.example.data.CloudAiCoach
import com.example.data.CoachChatMessage
import com.example.data.ExpenseCategory
import com.example.data.FirestoreFinanceRepository
import com.example.data.GeminiAiRepository
import com.example.data.MonthlyFlowPoint
import com.example.data.PreferencesRepository
import com.example.data.SavingsCurvePoint
import com.example.data.TransactionType
import com.example.data.UserSettings
import com.example.data.VaultSource
import com.example.export.FinancialReportData
import com.example.export.PdfReportGenerator
import com.example.firebase.FsBudget
import com.example.firebase.FsCoachTip
import com.example.firebase.FsSavingsGoal
import com.example.firebase.FsTransaction
import com.example.firebase.FsVaultEntry
import com.example.notifications.BudgetAlertNotifier
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class FinanceUiState(
    val settings: UserSettings = UserSettings(),
    val isLocked: Boolean = false,
    val isLoading: Boolean = true,
    val syncError: String? = null,
    val coachError: String? = null,
    val allTransactions: List<FsTransaction> = emptyList(),
    val currentMonthTransactions: List<FsTransaction> = emptyList(),
    val currentMonthLabel: String = "",
    val monthlyIncome: Double = 0.0,
    val monthlyExpenses: Double = 0.0,
    val monthlyNetSavings: Double = 0.0,
    val savingsRatePercent: Int = 0,
    val categoryBreakdowns: List<CategoryBreakdown> = emptyList(),
    val budgetAlerts: List<BudgetAlertItem> = emptyList(),
    val budgetsMap: Map<String, FsBudget> = emptyMap(),
    val monthlyFlows: List<MonthlyFlowPoint> = emptyList(),
    val savingsCurve: List<SavingsCurvePoint> = emptyList(),
    val vaultEntries: List<FsVaultEntry> = emptyList(),
    val vaultTotal: Double = 0.0,
    val roundUpTotal: Double = 0.0,
    val roundUpCount: Int = 0,
    val savingsGoals: List<FsSavingsGoal> = emptyList(),
    val coachTips: List<FsCoachTip> = emptyList(),
    val chatMessages: List<CoachChatMessage> = emptyList(),
    val isCoachThinking: Boolean = false,
    val isExportingPdf: Boolean = false
)

sealed interface UiEvent {
    data class ShowMessage(val text: String) : UiEvent
    data class ShareIntent(val intent: Intent) : UiEvent
}

private data class CloudSnapshot(
    val transactions: List<FsTransaction>,
    val budgets: List<FsBudget>,
    val vault: List<FsVaultEntry>,
    val goals: List<FsSavingsGoal>,
    val tips: List<FsCoachTip>
)

private data class LocalFlags(
    val unlocked: Boolean,
    val thinking: Boolean,
    val exporting: Boolean,
    val syncError: String?,
    val coachError: String?
)

class FinanceViewModel(
    private val app: Application,
    userId: String,
    firestore: FirebaseFirestore
) : ViewModel() {
    private val prefsRepo = PreferencesRepository(app)
    private val repo = FirestoreFinanceRepository(firestore, userId)
    private val aiCoach: CloudAiCoach = GeminiAiRepository()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private val _isUnlocked = MutableStateFlow(false)
    private val _isCoachThinking = MutableStateFlow(false)
    private val _isExportingPdf = MutableStateFlow(false)
    private val _syncError = MutableStateFlow<String?>(null)
    private val _coachError = MutableStateFlow<String?>(null)
    private val _chatMessages = MutableStateFlow<List<CoachChatMessage>>(
        listOf(
            CoachChatMessage(
                id = 1L,
                fromUser = false,
                text = "Bonjour ! Je suis votre coach financier ÉpargneZen propulsé par Gemini. Posez-moi une question sur vos dépenses, vos objectifs ou votre épargne du mois.",
                isPlaceholder = false
            )
        )
    )

    init {
        viewModelScope.launch {
            repo.ensureDefaultBudgets()
        }
    }

    private fun <T> unwrapFirestoreError(error: Throwable, fallbackMessage: String): String {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val root = fsError ?: error
        return root.message ?: fallbackMessage
    }

    private val cloudFlow = combine(
        repo.transactions.catch { e ->
            _syncError.value = unwrapFirestoreError<List<FsTransaction>>(e, "Erreur de synchronisation des opérations.")
            emit(emptyList())
        },
        repo.budgets.catch { e ->
            _syncError.value = unwrapFirestoreError<List<FsBudget>>(e, "Erreur de synchronisation des budgets.")
            emit(emptyList())
        },
        repo.vaultEntries.catch { e ->
            _syncError.value = unwrapFirestoreError<List<FsVaultEntry>>(e, "Erreur de synchronisation du coffre.")
            emit(emptyList())
        },
        repo.savingsGoals.catch { e ->
            _syncError.value = unwrapFirestoreError<List<FsSavingsGoal>>(e, "Erreur de synchronisation des objectifs.")
            emit(emptyList())
        },
        repo.coachTips.catch { e ->
            _syncError.value = unwrapFirestoreError<List<FsCoachTip>>(e, "Erreur de synchronisation des conseils.")
            emit(emptyList())
        }
    ) { transactions, budgets, vault, goals, tips ->
        CloudSnapshot(transactions, budgets, vault, goals, tips)
    }

    private val flagsFlow = combine(
        _isUnlocked,
        _isCoachThinking,
        _isExportingPdf,
        _syncError,
        _coachError
    ) { unlocked, thinking, exporting, syncErr, coachErr ->
        LocalFlags(unlocked, thinking, exporting, syncErr, coachErr)
    }

    val uiState: StateFlow<FinanceUiState> = combine(
        cloudFlow,
        prefsRepo.settings,
        flagsFlow,
        _chatMessages
    ) { snap, settings, flags, chat ->
        buildUiState(snap, settings, flags, chat)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = FinanceUiState(
            currentMonthLabel = formatMonthTitle(Calendar.getInstance()),
            isLoading = true
        )
    )

    private fun buildUiState(
        data: CloudSnapshot,
        settings: UserSettings,
        flags: LocalFlags,
        chat: List<CoachChatMessage>
    ): FinanceUiState {
        val nowCal = Calendar.getInstance()
        val curYear = nowCal.get(Calendar.YEAR)
        val curMonth = nowCal.get(Calendar.MONTH)

        val currentMonthTx = data.transactions.filter { tx ->
            val cal = Calendar.getInstance().apply { timeInMillis = tx.dateMillis }
            cal.get(Calendar.YEAR) == curYear && cal.get(Calendar.MONTH) == curMonth
        }

        val income = currentMonthTx
            .filter { it.type == TransactionType.INCOME.name }
            .sumOf { it.amount }
        val expenses = currentMonthTx
            .filter { it.type == TransactionType.EXPENSE.name }
            .sumOf { it.amount }
        val netSavings = income - expenses
        val savingsRate = if (income > 0.0) {
            ((netSavings / income) * 100.0).toInt().coerceIn(-100, 100)
        } else 0

        val budgetsMap = data.budgets.associateBy { it.categoryId }

        val groupedExpenses = currentMonthTx
            .filter { it.type == TransactionType.EXPENSE.name }
            .groupBy { ExpenseCategory.fromId(it.categoryId) }

        val breakdowns = ExpenseCategory.entries.mapNotNull { cat ->
            val spent = groupedExpenses[cat]?.sumOf { it.amount } ?: 0.0
            val budget = budgetsMap[cat.id]
            if (spent <= 0.0 && budget == null) null
            else CategoryBreakdown(
                category = cat,
                total = spent,
                percentage = if (expenses > 0.0) ((spent / expenses) * 100.0).toFloat() else 0f,
                budgetLimit = budget?.monthlyLimit,
                alertThresholdPercent = (budget?.alertThresholdPercent ?: 80L).toInt()
            )
        }.sortedByDescending { it.total }

        val alerts = breakdowns
            .filter { (it.isExceeded || it.isWarning) && it.budgetLimit != null }
            .map {
                BudgetAlertItem(
                    category = it.category,
                    spent = it.total,
                    limit = it.budgetLimit ?: 0.0,
                    isExceeded = it.isExceeded
                )
            }
            .sortedByDescending { it.isExceeded }

        val monthFmt = SimpleDateFormat("MMM", Locale.FRANCE)
        val monthlyFlows = (3 downTo 0).map { offset ->
            val cal = Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, -offset)
            }
            val y = cal.get(Calendar.YEAR)
            val m = cal.get(Calendar.MONTH)
            val txs = data.transactions.filter {
                val tc = Calendar.getInstance().apply { timeInMillis = it.dateMillis }
                tc.get(Calendar.YEAR) == y && tc.get(Calendar.MONTH) == m
            }
            MonthlyFlowPoint(
                monthLabel = monthFmt.format(cal.time).replaceFirstChar { it.uppercase() },
                income = txs.filter { it.type == TransactionType.INCOME.name }.sumOf { it.amount },
                expense = txs.filter { it.type == TransactionType.EXPENSE.name }.sumOf { it.amount }
            )
        }

        var cumulative = 0.0
        val savingsCurve = monthlyFlows.map { point ->
            cumulative += point.netSavings
            SavingsCurvePoint(label = point.monthLabel, cumulativeSavings = cumulative)
        }

        val vaultTotal = data.vault.sumOf { it.amount }
        val roundUpEntries = data.vault.filter { it.source == VaultSource.ROUND_UP.name }

        return FinanceUiState(
            settings = settings,
            isLocked = settings.biometricEnabled && !flags.unlocked,
            isLoading = false,
            syncError = flags.syncError,
            coachError = flags.coachError,
            allTransactions = data.transactions,
            currentMonthTransactions = currentMonthTx,
            currentMonthLabel = formatMonthTitle(nowCal),
            monthlyIncome = income,
            monthlyExpenses = expenses,
            monthlyNetSavings = netSavings,
            savingsRatePercent = savingsRate,
            categoryBreakdowns = breakdowns,
            budgetAlerts = alerts,
            budgetsMap = budgetsMap,
            monthlyFlows = monthlyFlows,
            savingsCurve = savingsCurve,
            vaultEntries = data.vault,
            vaultTotal = vaultTotal,
            roundUpTotal = roundUpEntries.sumOf { it.amount },
            roundUpCount = roundUpEntries.size,
            savingsGoals = data.goals,
            coachTips = data.tips,
            chatMessages = chat,
            isCoachThinking = flags.thinking,
            isExportingPdf = flags.exporting
        )
    }

    private fun formatMonthTitle(cal: Calendar): String {
        val raw = SimpleDateFormat("MMMM yyyy", Locale.FRANCE).format(cal.time)
        return raw.replaceFirstChar { it.uppercase() }
    }

    fun unlockApp() {
        _isUnlocked.value = true
    }

    fun lockAppNow() {
        _isUnlocked.value = false
    }

    fun addTransaction(
        title: String,
        amount: Double,
        type: TransactionType,
        categoryId: String,
        note: String,
        dateMillis: Long
    ) {
        viewModelScope.launch {
            val s = uiState.value.settings
            val res = repo.addTransaction(
                title = title,
                amount = amount,
                type = type,
                categoryId = categoryId,
                note = note,
                dateMillis = dateMillis,
                roundUpEnabled = s.roundUpEnabled,
                roundUpStep = s.roundUpStep
            )
            res.onSuccess { (_, roundUp) ->
                if (type == TransactionType.EXPENSE) {
                    val cat = ExpenseCategory.fromId(categoryId)
                    val currentSpent = uiState.value.categoryBreakdowns.firstOrNull { it.category == cat }?.total ?: 0.0
                    val newSpent = currentSpent + amount
                    val budget = uiState.value.budgetsMap[cat.id]
                    val limit = budget?.monthlyLimit
                    val threshold = (budget?.alertThresholdPercent ?: 80L).toInt()
                    if (s.budgetAlertsEnabled && limit != null && limit > 0.0) {
                        val ratio = (newSpent / limit) * 100.0
                        if (ratio >= threshold) {
                            BudgetAlertNotifier.sendBudgetAlert(
                                context = app,
                                category = cat,
                                spent = newSpent,
                                limit = limit,
                                currency = s.currencySymbol,
                                isExceeded = ratio > 100.0
                            )
                        }
                    }
                }
                val msg = if (roundUp > 0.0) {
                    "Opération ajoutée • +${String.format(Locale.FRANCE, "%.2f", roundUp)} ${s.currencySymbol} versés au coffre"
                } else {
                    "Opération enregistrée dans le cloud"
                }
                _events.emit(UiEvent.ShowMessage(msg))
            }.onFailure { err ->
                _events.emit(UiEvent.ShowMessage(err.localizedMessage ?: "Échec de l'enregistrement."))
            }
        }
    }

    fun updateTransaction(
        existing: FsTransaction,
        title: String,
        amount: Double,
        type: TransactionType,
        categoryId: String,
        note: String,
        dateMillis: Long
    ) {
        viewModelScope.launch {
            val s = uiState.value.settings
            repo.updateTransaction(
                existing = existing,
                title = title,
                amount = amount,
                type = type,
                categoryId = categoryId,
                note = note,
                dateMillis = dateMillis,
                roundUpEnabled = s.roundUpEnabled,
                roundUpStep = s.roundUpStep
            ).onSuccess {
                _events.emit(UiEvent.ShowMessage("Opération mise à jour"))
            }.onFailure { err ->
                _events.emit(UiEvent.ShowMessage(err.localizedMessage ?: "Échec de la mise à jour."))
            }
        }
    }

    fun deleteTransaction(id: String) {
        viewModelScope.launch {
            repo.deleteTransaction(id)
                .onSuccess { _events.emit(UiEvent.ShowMessage("Opération supprimée")) }
                .onFailure { err -> _events.emit(UiEvent.ShowMessage(err.localizedMessage ?: "Échec de suppression.")) }
        }
    }

    fun saveBudget(category: ExpenseCategory, limit: Double, thresholdPercent: Int = 80) {
        viewModelScope.launch {
            repo.saveBudget(category.id, limit, thresholdPercent)
                .onSuccess { _events.emit(UiEvent.ShowMessage("Budget ${category.label} enregistré")) }
                .onFailure { err -> _events.emit(UiEvent.ShowMessage(err.localizedMessage ?: "Échec budget.")) }
        }
    }

    fun addManualVaultDeposit(amount: Double, description: String) {
        viewModelScope.launch {
            repo.addManualVaultDeposit(amount, description)
                .onSuccess { _events.emit(UiEvent.ShowMessage("Dépôt ajouté au coffre virtuel")) }
                .onFailure { err -> _events.emit(UiEvent.ShowMessage(err.localizedMessage ?: "Échec du dépôt.")) }
        }
    }

    fun addSavingsGoal(title: String, targetAmount: Double, initialAmount: Double, iconKey: String) {
        viewModelScope.launch {
            repo.addSavingsGoal(title, targetAmount, initialAmount, iconKey)
                .onSuccess { _events.emit(UiEvent.ShowMessage("Objectif créé")) }
                .onFailure { err -> _events.emit(UiEvent.ShowMessage(err.localizedMessage ?: "Échec de création.")) }
        }
    }

    fun contributeToGoal(goal: FsSavingsGoal, amount: Double) {
        viewModelScope.launch {
            repo.contributeToGoal(goal, amount)
                .onSuccess { _events.emit(UiEvent.ShowMessage("Versement ajouté à « ${goal.title} »")) }
                .onFailure { err -> _events.emit(UiEvent.ShowMessage(err.localizedMessage ?: "Échec du versement.")) }
        }
    }

    fun deleteGoal(goal: FsSavingsGoal) {
        viewModelScope.launch {
            repo.deleteGoal(goal.id)
                .onSuccess { _events.emit(UiEvent.ShowMessage("Objectif supprimé")) }
                .onFailure { err -> _events.emit(UiEvent.ShowMessage(err.localizedMessage ?: "Échec de suppression.")) }
        }
    }

    fun refreshWeeklyCoachTips() {
        viewModelScope.launch {
            _isCoachThinking.value = true
            _coachError.value = null
            val s = uiState.value
            val aiResult = aiCoach.generateWeeklyTips(
                monthlyIncome = s.monthlyIncome,
                monthlyExpenses = s.monthlyExpenses,
                categoryTotals = s.categoryBreakdowns,
                vaultTotal = s.vaultTotal,
                currency = s.settings.currencySymbol
            )
            aiResult.onSuccess { tips ->
                repo.replaceCoachTips(tips)
                    .onSuccess { _events.emit(UiEvent.ShowMessage("Analyse Gemini de la semaine mise à jour")) }
                    .onFailure { err -> _coachError.value = err.localizedMessage }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Impossible de contacter le coach Gemini."
                _coachError.value = msg
                _events.emit(UiEvent.ShowMessage(msg))
            }
            _isCoachThinking.value = false
        }
    }

    fun sendCoachMessage(question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _coachError.value = null
            val userMsgId = (_chatMessages.value.maxOfOrNull { it.id } ?: 0L) + 1L
            val replyMsgId = userMsgId + 1L
            _chatMessages.value = _chatMessages.value + CoachChatMessage(
                id = userMsgId,
                fromUser = true,
                text = trimmed
            )
            _isCoachThinking.value = true
            val s = uiState.value
            val result = aiCoach.askFinancialCoachStream(
                question = trimmed,
                monthlyIncome = s.monthlyIncome,
                monthlyExpenses = s.monthlyExpenses,
                categoryTotals = s.categoryBreakdowns,
                vaultTotal = s.vaultTotal,
                currency = s.settings.currencySymbol,
                onPartial = { partial ->
                    val current = _chatMessages.value
                    val idx = current.indexOfFirst { it.id == replyMsgId }
                    if (idx >= 0) {
                        _chatMessages.value = current.toMutableList().apply {
                            this[idx] = CoachChatMessage(replyMsgId, false, partial)
                        }
                    } else {
                        _chatMessages.value = current + CoachChatMessage(replyMsgId, false, partial)
                    }
                }
            )
            result.onFailure { err ->
                val msg = err.localizedMessage ?: "Le coach Gemini est momentanément indisponible."
                _coachError.value = msg
                _events.emit(UiEvent.ShowMessage(msg))
            }
            _isCoachThinking.value = false
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setBiometricEnabled(enabled)
            if (enabled) _isUnlocked.value = true
            _events.emit(
                UiEvent.ShowMessage(
                    if (enabled) "Verrouillage biométrique activé" else "Verrouillage biométrique désactivé"
                )
            )
        }
    }

    fun setRoundUpEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setRoundUpEnabled(enabled) }
    }

    fun setRoundUpStep(step: Double) {
        viewModelScope.launch {
            prefsRepo.setRoundUpStep(step)
            _events.emit(UiEvent.ShowMessage("Arrondi réglé à ${step.toInt()} ${uiState.value.settings.currencySymbol}"))
        }
    }

    fun setCurrencySymbol(symbol: String) {
        viewModelScope.launch { prefsRepo.setCurrencySymbol(symbol) }
    }

    fun setMonthlySavingsTarget(target: Double) {
        viewModelScope.launch {
            prefsRepo.setMonthlySavingsTarget(target)
            _events.emit(UiEvent.ShowMessage("Objectif mensuel mis à jour"))
        }
    }

    fun setBudgetAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBudgetAlertsEnabled(enabled) }
    }

    fun loadSampleData() {
        viewModelScope.launch {
            repo.seedSampleData(uiState.value.settings.roundUpStep)
                .onSuccess { _events.emit(UiEvent.ShowMessage("Données d'exemple enregistrées dans Firestore")) }
                .onFailure { err -> _events.emit(UiEvent.ShowMessage(err.localizedMessage ?: "Échec du chargement.")) }
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            repo.clearAllUserData()
                .onSuccess { _events.emit(UiEvent.ShowMessage("Toutes vos opérations ont été effacées")) }
                .onFailure { err -> _events.emit(UiEvent.ShowMessage(err.localizedMessage ?: "Échec de suppression.")) }
        }
    }

    private fun buildReportData(): FinancialReportData {
        val s = uiState.value
        return FinancialReportData(
            periodLabel = s.currentMonthLabel,
            currency = s.settings.currencySymbol,
            totalIncome = s.monthlyIncome,
            totalExpense = s.monthlyExpenses,
            netSavings = s.monthlyNetSavings,
            vaultTotal = s.vaultTotal,
            roundUpTotal = s.roundUpTotal,
            categories = s.categoryBreakdowns,
            transactions = s.allTransactions,
            coachTips = s.coachTips
        )
    }

    fun exportAndSharePdf() {
        viewModelScope.launch {
            _isExportingPdf.value = true
            val result = withContext(Dispatchers.IO) {
                runCatching { PdfReportGenerator.writeToCacheAndShare(app, buildReportData()) }
            }
            _isExportingPdf.value = false
            result.onSuccess { _events.emit(UiEvent.ShareIntent(it)) }
                .onFailure { err -> _events.emit(UiEvent.ShowMessage("Erreur PDF : ${err.localizedMessage}")) }
        }
    }

    fun exportPdfToUri(uri: Uri) {
        viewModelScope.launch {
            _isExportingPdf.value = true
            val result = withContext(Dispatchers.IO) {
                runCatching { PdfReportGenerator.writeToUri(app, uri, buildReportData()) }
            }
            _isExportingPdf.value = false
            result.onSuccess { _events.emit(UiEvent.ShowMessage("Rapport PDF enregistré avec succès")) }
                .onFailure { err -> _events.emit(UiEvent.ShowMessage("Impossible d'enregistrer le PDF : ${err.localizedMessage}")) }
        }
    }

    fun suggestedPdfFilename(): String {
        val stamp = SimpleDateFormat("yyyy-MM", Locale.FRANCE).format(Date())
        return "EpargneZen_Bilan_$stamp.pdf"
    }
}
