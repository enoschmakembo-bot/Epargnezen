package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class FinanceRepository(
    private val dao: FinanceDao,
    private val prefs: PreferencesRepository
) {
    val transactions: Flow<List<TransactionEntity>> = dao.observeTransactions()
    val budgets: Flow<List<BudgetEntity>> = dao.observeBudgets()
    val vaultEntries: Flow<List<VaultEntryEntity>> = dao.observeVaultEntries()
    val savingsGoals: Flow<List<SavingsGoalEntity>> = dao.observeSavingsGoals()
    val coachTips: Flow<List<CoachTipEntity>> = dao.observeCoachTips()
    val settings: Flow<UserSettings> = prefs.settings

    suspend fun ensureSeeded(aiRepository: AiRepository) {
        val currentSettings = prefs.settings.first()
        if (currentSettings.initialSeedDone) return

        if (dao.budgetCount() == 0) {
            dao.upsertBudgets(SampleDataFactory.defaultBudgets())
        }
        if (dao.transactionCount() == 0) {
            seedSampleDataset(aiRepository)
        }
        prefs.markInitialSeedDone()
    }

    suspend fun seedSampleDataset(aiRepository: AiRepository) {
        val currentSettings = prefs.settings.first()
        dao.clearTransactions()
        dao.clearVaultEntries()
        dao.clearGoals()
        dao.clearCoachTips()
        dao.upsertBudgets(SampleDataFactory.defaultBudgets())

        val txList = SampleDataFactory.sampleTransactions(currentSettings.roundUpStep)
        txList.forEach { tx ->
            val insertedId = dao.insertTransaction(tx)
            if (tx.type == TransactionType.EXPENSE.name && tx.roundUpAmount > 0.0) {
                dao.insertVaultEntry(
                    VaultEntryEntity(
                        amount = tx.roundUpAmount,
                        source = VaultSource.ROUND_UP.name,
                        relatedTransactionId = insertedId,
                        description = "Arrondi sur ${tx.title}",
                        dateMillis = tx.dateMillis
                    )
                )
            }
        }
        dao.insertVaultEntries(SampleDataFactory.sampleManualVaultEntries())
        dao.insertGoals(SampleDataFactory.sampleGoals())

        val tips = aiRepository.generateWeeklyTips(
            monthlyIncome = 3020.0,
            monthlyExpenses = 1656.82,
            categoryTotals = listOf(
                CategoryBreakdown(ExpenseCategory.DINING, 207.10, 12.5f, 180.0, 80),
                CategoryBreakdown(ExpenseCategory.GROCERIES, 299.10, 18.0f, 420.0, 80),
                CategoryBreakdown(ExpenseCategory.SUBSCRIPTIONS, 62.97, 3.8f, 65.0, 80)
            ),
            vaultTotal = 248.40,
            currency = currentSettings.currencySymbol
        )
        dao.insertCoachTips(tips)
    }

    suspend fun clearAllUserData() {
        dao.clearTransactions()
        dao.clearVaultEntries()
        dao.clearGoals()
        dao.clearCoachTips()
    }

    suspend fun addTransaction(
        title: String,
        amount: Double,
        type: TransactionType,
        categoryId: String,
        note: String,
        dateMillis: Long,
        roundUpEnabled: Boolean,
        roundUpStep: Double
    ): Pair<Long, Double> {
        val roundUp = if (type == TransactionType.EXPENSE && roundUpEnabled) {
            computeRoundUp(amount, roundUpStep)
        } else {
            0.0
        }
        val txId = dao.insertTransaction(
            TransactionEntity(
                title = title.trim(),
                amount = amount,
                type = type.name,
                categoryId = categoryId,
                note = note.trim(),
                dateMillis = dateMillis,
                roundUpAmount = roundUp
            )
        )
        if (roundUp > 0.0) {
            dao.insertVaultEntry(
                VaultEntryEntity(
                    amount = roundUp,
                    source = VaultSource.ROUND_UP.name,
                    relatedTransactionId = txId,
                    description = "Arrondi sur ${title.trim()}",
                    dateMillis = dateMillis
                )
            )
        }
        return txId to roundUp
    }

    suspend fun updateTransaction(
        existing: TransactionEntity,
        title: String,
        amount: Double,
        type: TransactionType,
        categoryId: String,
        note: String,
        dateMillis: Long,
        roundUpEnabled: Boolean,
        roundUpStep: Double
    ) {
        val roundUp = if (type == TransactionType.EXPENSE && roundUpEnabled) {
            computeRoundUp(amount, roundUpStep)
        } else {
            0.0
        }
        dao.updateTransaction(
            existing.copy(
                title = title.trim(),
                amount = amount,
                type = type.name,
                categoryId = categoryId,
                note = note.trim(),
                dateMillis = dateMillis,
                roundUpAmount = roundUp
            )
        )
        dao.deleteVaultEntriesForTransaction(existing.id)
        if (roundUp > 0.0) {
            dao.insertVaultEntry(
                VaultEntryEntity(
                    amount = roundUp,
                    source = VaultSource.ROUND_UP.name,
                    relatedTransactionId = existing.id,
                    description = "Arrondi sur ${title.trim()}",
                    dateMillis = dateMillis
                )
            )
        }
    }

    suspend fun deleteTransaction(id: Long) {
        dao.deleteVaultEntriesForTransaction(id)
        dao.deleteTransactionById(id)
    }

    suspend fun saveBudget(categoryId: String, monthlyLimit: Double, alertThresholdPercent: Int = 80) {
        dao.upsertBudget(
            BudgetEntity(
                categoryId = categoryId,
                monthlyLimit = monthlyLimit,
                alertThresholdPercent = alertThresholdPercent.coerceIn(50, 100)
            )
        )
    }

    suspend fun addManualVaultDeposit(amount: Double, description: String) {
        dao.insertVaultEntry(
            VaultEntryEntity(
                amount = amount,
                source = VaultSource.MANUAL.name,
                description = description.ifBlank { "Dépôt manuel dans le coffre" },
                dateMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun addSavingsGoal(title: String, targetAmount: Double, initialAmount: Double, iconKey: String) {
        dao.insertGoal(
            SavingsGoalEntity(
                title = title.trim(),
                targetAmount = targetAmount,
                savedAmount = initialAmount.coerceAtLeast(0.0),
                iconKey = iconKey,
                createdAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun contributeToGoal(goal: SavingsGoalEntity, amount: Double) {
        val updated = goal.copy(savedAmount = (goal.savedAmount + amount).coerceAtLeast(0.0))
        dao.updateGoal(updated)
        dao.insertVaultEntry(
            VaultEntryEntity(
                amount = amount,
                source = VaultSource.GOAL_TRANSFER.name,
                description = "Objectif : ${goal.title}",
                dateMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteGoal(id: Long) {
        dao.deleteGoalById(id)
    }

    suspend fun replaceCoachTips(tips: List<CoachTipEntity>) {
        dao.clearCoachTips()
        dao.insertCoachTips(tips)
    }
}
