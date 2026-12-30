package com.example.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FsTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val type: String = "EXPENSE",
    val categoryId: String = "other",
    val note: String = "",
    val dateMillis: Long = 0L,
    val roundUpAmount: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FsBudget(
    @DocumentId val id: String = "",
    val userId: String = "",
    val categoryId: String = "",
    val monthlyLimit: Double = 0.0,
    val alertThresholdPercent: Long = 80L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FsVaultEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val amount: Double = 0.0,
    val source: String = "ROUND_UP",
    val relatedTransactionId: String? = null,
    val description: String = "",
    val dateMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FsSavingsGoal(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val targetAmount: Double = 0.0,
    val savedAmount: Double = 0.0,
    val iconKey: String = "savings",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FsCoachTip(
    @DocumentId val id: String = "",
    val userId: String = "",
    val weekLabel: String = "",
    val title: String = "",
    val summary: String = "",
    val potentialMonthlySavings: Double = 0.0,
    val categoryId: String = "other",
    @ServerTimestamp val createdAt: Timestamp? = null
)
