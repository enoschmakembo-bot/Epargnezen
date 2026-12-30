package com.example.data

import com.example.firebase.FsBudget
import com.example.firebase.FsCoachTip
import com.example.firebase.FsSavingsGoal
import com.example.firebase.FsTransaction
import com.example.firebase.FsVaultEntry
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Calendar

class FirestoreFinanceRepository(
    private val db: FirebaseFirestore,
    private val userId: String
) {
    private val auth = Firebase.auth

    private fun requireUserId(): String {
        val current = auth.currentUser?.uid
        if (current.isNullOrBlank() || current != userId) {
            throw IllegalStateException("Utilisateur non authentifié ou session modifiée.")
        }
        return current
    }

    private fun userDoc(uid: String = userId) = db.collection("users").document(uid)

    private inline fun <reified T> observeSubcollection(
        subcollection: String,
        orderByField: String? = null,
        descending: Boolean = true
    ): Flow<List<T>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/$subcollection"
        var query: Query = userDoc(uid).collection(subcollection)
        if (orderByField != null) {
            query = query.orderBy(
                orderByField,
                if (descending) Query.Direction.DESCENDING else Query.Direction.ASCENDING
            )
        }
        emitAll(
            query.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        T::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    val transactions: Flow<List<FsTransaction>> =
        observeSubcollection("transactions", orderByField = "dateMillis", descending = true)

    val budgets: Flow<List<FsBudget>> =
        observeSubcollection("budgets")

    val vaultEntries: Flow<List<FsVaultEntry>> =
        observeSubcollection("vault_entries", orderByField = "dateMillis", descending = true)

    val savingsGoals: Flow<List<FsSavingsGoal>> =
        observeSubcollection("savings_goals", orderByField = "createdAt", descending = true)

    val coachTips: Flow<List<FsCoachTip>> =
        observeSubcollection("coach_tips", orderByField = "createdAt", descending = true)

    suspend fun ensureDefaultBudgets(): Result<Unit> {
        var docPath = "users/$userId/budgets"
        return try {
            val uid = requireUserId()
            val col = userDoc(uid).collection("budgets")
            val existing = col.get().await()
            if (existing.isEmpty) {
                val batch = db.batch()
                ExpenseCategory.entries
                    .filter { it != ExpenseCategory.OTHER }
                    .forEach { cat ->
                        val ref = col.document(cat.id)
                        val payload = mapOf(
                            "userId" to uid,
                            "categoryId" to cat.id,
                            "monthlyLimit" to cat.defaultBudget,
                            "alertThresholdPercent" to 80L,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        batch.set(ref, payload)
                    }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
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
    ): Result<Pair<String, Double>> {
        var docPath = "users/$userId/transactions"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(120)
            require(cleanTitle.isNotEmpty()) { "Libellé requis." }
            require(amount > 0.0 && amount <= 100_000_000.0) { "Montant invalide." }

            val roundUp = if (type == TransactionType.EXPENSE && roundUpEnabled) {
                computeRoundUp(amount, roundUpStep).coerceIn(0.0, 10_000.0)
            } else 0.0

            val txRef = userDoc(uid).collection("transactions").document()
            docPath = txRef.path

            val txPayload = buildMap<String, Any> {
                put("userId", uid)
                put("title", cleanTitle)
                put("amount", amount)
                put("type", type.name)
                put("categoryId", categoryId.take(40))
                if (note.isNotBlank()) put("note", note.trim().take(500))
                put("dateMillis", dateMillis.coerceAtLeast(1L))
                put("roundUpAmount", roundUp)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val batch = db.batch()
            batch.set(txRef, txPayload)

            if (roundUp > 0.0) {
                val vaultRef = userDoc(uid).collection("vault_entries").document()
                val vaultPayload = mapOf(
                    "userId" to uid,
                    "amount" to roundUp,
                    "source" to VaultSource.ROUND_UP.name,
                    "relatedTransactionId" to txRef.id,
                    "description" to "Arrondi sur $cleanTitle".take(200),
                    "dateMillis" to dateMillis.coerceAtLeast(1L),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                batch.set(vaultRef, vaultPayload)
            }

            batch.commit().await()
            Result.success(txRef.id to roundUp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTransaction(
        existing: FsTransaction,
        title: String,
        amount: Double,
        type: TransactionType,
        categoryId: String,
        note: String,
        dateMillis: Long,
        roundUpEnabled: Boolean,
        roundUpStep: Double
    ): Result<Unit> {
        var docPath = "users/$userId/transactions/${existing.id}"
        return try {
            val uid = requireUserId()
            require(existing.id.isNotBlank()) { "ID d'opération manquant." }
            val cleanTitle = title.trim().take(120)
            require(cleanTitle.isNotEmpty() && amount > 0.0) { "Données invalides." }

            val roundUp = if (type == TransactionType.EXPENSE && roundUpEnabled) {
                computeRoundUp(amount, roundUpStep).coerceIn(0.0, 10_000.0)
            } else 0.0

            val txRef = userDoc(uid).collection("transactions").document(existing.id)
            docPath = txRef.path

            val updatePayload = buildMap<String, Any> {
                put("title", cleanTitle)
                put("amount", amount)
                put("type", type.name)
                put("categoryId", categoryId.take(40))
                put("note", note.trim().take(500))
                put("dateMillis", dateMillis.coerceAtLeast(1L))
                put("roundUpAmount", roundUp)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            txRef.update(updatePayload).await()

            // Refresh linked vault round-up entries
            val linked = userDoc(uid).collection("vault_entries")
                .whereEqualTo("relatedTransactionId", existing.id)
                .get()
                .await()
            val batch = db.batch()
            linked.documents.forEach { batch.delete(it.reference) }
            if (roundUp > 0.0) {
                val newRef = userDoc(uid).collection("vault_entries").document()
                batch.set(
                    newRef,
                    mapOf(
                        "userId" to uid,
                        "amount" to roundUp,
                        "source" to VaultSource.ROUND_UP.name,
                        "relatedTransactionId" to existing.id,
                        "description" to "Arrondi sur $cleanTitle".take(200),
                        "dateMillis" to dateMillis.coerceAtLeast(1L),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTransaction(transactionId: String): Result<Unit> {
        var docPath = "users/$userId/transactions/$transactionId"
        return try {
            val uid = requireUserId()
            require(transactionId.isNotBlank())
            val txRef = userDoc(uid).collection("transactions").document(transactionId)
            docPath = txRef.path

            val linked = userDoc(uid).collection("vault_entries")
                .whereEqualTo("relatedTransactionId", transactionId)
                .get()
                .await()
            val batch = db.batch()
            linked.documents.forEach { batch.delete(it.reference) }
            batch.delete(txRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveBudget(
        categoryId: String,
        monthlyLimit: Double,
        alertThresholdPercent: Int
    ): Result<Unit> {
        var docPath = "users/$userId/budgets/$categoryId"
        return try {
            val uid = requireUserId()
            require(monthlyLimit > 0.0) { "Plafond invalide." }
            val safeThreshold = alertThresholdPercent.coerceIn(50, 100).toLong()
            val ref = userDoc(uid).collection("budgets").document(categoryId)
            docPath = ref.path
            val snapshot = ref.get().await()
            if (snapshot.exists()) {
                ref.update(
                    mapOf(
                        "monthlyLimit" to monthlyLimit,
                        "alertThresholdPercent" to safeThreshold,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "categoryId" to categoryId,
                        "monthlyLimit" to monthlyLimit,
                        "alertThresholdPercent" to safeThreshold,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addManualVaultDeposit(amount: Double, description: String): Result<Unit> {
        var docPath = "users/$userId/vault_entries"
        return try {
            val uid = requireUserId()
            require(amount > 0.0)
            val ref = userDoc(uid).collection("vault_entries").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "amount" to amount,
                    "source" to VaultSource.MANUAL.name,
                    "description" to description.trim().ifBlank { "Dépôt manuel dans le coffre" }.take(200),
                    "dateMillis" to System.currentTimeMillis(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addSavingsGoal(
        title: String,
        targetAmount: Double,
        initialAmount: Double,
        iconKey: String
    ): Result<Unit> {
        var docPath = "users/$userId/savings_goals"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(100)
            require(cleanTitle.isNotEmpty() && targetAmount > 0.0)
            val ref = userDoc(uid).collection("savings_goals").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "targetAmount" to targetAmount,
                    "savedAmount" to initialAmount.coerceAtLeast(0.0),
                    "iconKey" to iconKey.take(30),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun contributeToGoal(goal: FsSavingsGoal, amount: Double): Result<Unit> {
        var docPath = "users/$userId/savings_goals/${goal.id}"
        return try {
            val uid = requireUserId()
            require(goal.id.isNotBlank() && amount > 0.0)
            val goalRef = userDoc(uid).collection("savings_goals").document(goal.id)
            docPath = goalRef.path
            val vaultRef = userDoc(uid).collection("vault_entries").document()

            val batch = db.batch()
            batch.update(
                goalRef,
                mapOf(
                    "savedAmount" to (goal.savedAmount + amount).coerceAtLeast(0.0),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                vaultRef,
                mapOf(
                    "userId" to uid,
                    "amount" to amount,
                    "source" to VaultSource.GOAL_TRANSFER.name,
                    "description" to "Objectif : ${goal.title}".take(200),
                    "dateMillis" to System.currentTimeMillis(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteGoal(goalId: String): Result<Unit> {
        var docPath = "users/$userId/savings_goals/$goalId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("savings_goals").document(goalId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun replaceCoachTips(tips: List<FsCoachTip>): Result<Unit> {
        var docPath = "users/$userId/coach_tips"
        return try {
            val uid = requireUserId()
            val col = userDoc(uid).collection("coach_tips")
            val old = col.get().await()
            val batch = db.batch()
            old.documents.forEach { batch.delete(it.reference) }
            tips.forEach { tip ->
                val ref = col.document()
                batch.set(
                    ref,
                    mapOf(
                        "userId" to uid,
                        "weekLabel" to tip.weekLabel.take(30),
                        "title" to tip.title.take(120),
                        "summary" to tip.summary.take(800),
                        "potentialMonthlySavings" to tip.potentialMonthlySavings.coerceAtLeast(0.0),
                        "categoryId" to tip.categoryId.take(40),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAllUserData(): Result<Unit> {
        var docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            val collections = listOf("transactions", "vault_entries", "savings_goals", "coach_tips")
            collections.forEach { name ->
                val docs = userDoc(uid).collection(name).get().await().documents
                docs.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun seedSampleData(roundUpStep: Double): Result<Unit> {
        var docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            ensureDefaultBudgets()
            clearAllUserData()

            val samples = SampleDataFactory.sampleTransactions(roundUpStep)
            val batch = db.batch()
            val txCol = userDoc(uid).collection("transactions")
            val vaultCol = userDoc(uid).collection("vault_entries")
            val goalsCol = userDoc(uid).collection("savings_goals")

            samples.forEach { tx ->
                val txRef = txCol.document()
                val txPayload = buildMap<String, Any> {
                    put("userId", uid)
                    put("title", tx.title.take(120))
                    put("amount", tx.amount)
                    put("type", tx.type)
                    put("categoryId", tx.categoryId)
                    if (tx.note.isNotBlank()) put("note", tx.note.take(500))
                    put("dateMillis", tx.dateMillis)
                    put("roundUpAmount", tx.roundUpAmount)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                batch.set(txRef, txPayload)
                if (tx.type == TransactionType.EXPENSE.name && tx.roundUpAmount > 0.0) {
                    val vRef = vaultCol.document()
                    batch.set(
                        vRef,
                        mapOf(
                            "userId" to uid,
                            "amount" to tx.roundUpAmount,
                            "source" to VaultSource.ROUND_UP.name,
                            "relatedTransactionId" to txRef.id,
                            "description" to "Arrondi sur ${tx.title}".take(200),
                            "dateMillis" to tx.dateMillis,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            SampleDataFactory.sampleManualVaultEntries().forEach { v ->
                val vRef = vaultCol.document()
                batch.set(
                    vRef,
                    mapOf(
                        "userId" to uid,
                        "amount" to v.amount,
                        "source" to v.source,
                        "description" to v.description.take(200),
                        "dateMillis" to v.dateMillis,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            SampleDataFactory.sampleGoals().forEach { g ->
                val gRef = goalsCol.document()
                batch.set(
                    gRef,
                    mapOf(
                        "userId" to uid,
                        "title" to g.title.take(100),
                        "targetAmount" to g.targetAmount,
                        "savedAmount" to g.savedAmount,
                        "iconKey" to g.iconKey,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
