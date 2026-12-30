package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amount: Double,
    val type: String, // "EXPENSE" | "INCOME"
    val categoryId: String,
    val note: String = "",
    val dateMillis: Long = System.currentTimeMillis(),
    val roundUpAmount: Double = 0.0
)

@Entity(tableName = "budgets")
data class BudgetEntity(
    @PrimaryKey val categoryId: String,
    val monthlyLimit: Double,
    val alertThresholdPercent: Int = 80
)

@Entity(tableName = "vault_entries")
data class VaultEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Double,
    val source: String, // "ROUND_UP" | "MANUAL" | "GOAL_TRANSFER"
    val relatedTransactionId: Long? = null,
    val description: String,
    val dateMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "savings_goals")
data class SavingsGoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val targetAmount: Double,
    val savedAmount: Double = 0.0,
    val iconKey: String = "savings",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "coach_tips")
data class CoachTipEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val weekLabel: String,
    val title: String,
    val summary: String,
    val potentialMonthlySavings: Double,
    val categoryId: String,
    val isSamplePlaceholder: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis()
)
