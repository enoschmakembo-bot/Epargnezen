package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FinanceDao {
    // Transactions
    @Query("SELECT * FROM transactions ORDER BY dateMillis DESC, id DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(entity: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactions(entities: List<TransactionEntity>)

    @Update
    suspend fun updateTransaction(entity: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransactionById(id: Long)

    @Query("DELETE FROM transactions")
    suspend fun clearTransactions()

    // Budgets
    @Query("SELECT * FROM budgets ORDER BY categoryId ASC")
    fun observeBudgets(): Flow<List<BudgetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(entity: BudgetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudgets(entities: List<BudgetEntity>)

    @Query("DELETE FROM budgets WHERE categoryId = :categoryId")
    suspend fun deleteBudget(categoryId: String)

    // Vault entries
    @Query("SELECT * FROM vault_entries ORDER BY dateMillis DESC, id DESC")
    fun observeVaultEntries(): Flow<List<VaultEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVaultEntry(entity: VaultEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVaultEntries(entities: List<VaultEntryEntity>)

    @Query("DELETE FROM vault_entries WHERE relatedTransactionId = :txId")
    suspend fun deleteVaultEntriesForTransaction(txId: Long)

    @Query("DELETE FROM vault_entries")
    suspend fun clearVaultEntries()

    // Savings goals
    @Query("SELECT * FROM savings_goals ORDER BY createdAtMillis DESC")
    fun observeSavingsGoals(): Flow<List<SavingsGoalEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoal(entity: SavingsGoalEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoals(entities: List<SavingsGoalEntity>)

    @Update
    suspend fun updateGoal(entity: SavingsGoalEntity)

    @Query("DELETE FROM savings_goals WHERE id = :id")
    suspend fun deleteGoalById(id: Long)

    @Query("DELETE FROM savings_goals")
    suspend fun clearGoals()

    // Coach tips
    @Query("SELECT * FROM coach_tips ORDER BY createdAtMillis DESC, id DESC")
    fun observeCoachTips(): Flow<List<CoachTipEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCoachTips(entities: List<CoachTipEntity>)

    @Query("DELETE FROM coach_tips")
    suspend fun clearCoachTips()

    // Counts for safe seeding
    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun transactionCount(): Int

    @Query("SELECT COUNT(*) FROM budgets")
    suspend fun budgetCount(): Int
}
