package com.example.data

import android.util.Log
import com.example.firebase.FsCoachTip
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "GeminiAiRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

interface CloudAiCoach {
    suspend fun generateWeeklyTips(
        monthlyIncome: Double,
        monthlyExpenses: Double,
        categoryTotals: List<CategoryBreakdown>,
        vaultTotal: Double,
        currency: String
    ): Result<List<FsCoachTip>>

    suspend fun askFinancialCoachStream(
        question: String,
        monthlyIncome: Double,
        monthlyExpenses: Double,
        categoryTotals: List<CategoryBreakdown>,
        vaultTotal: Double,
        currency: String,
        onPartial: (String) -> Unit
    ): Result<String>
}

class GeminiAiRepository : CloudAiCoach {
    private val tipsSchema = Schema.obj(
        properties = mapOf(
            "tips" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Titre court en français (max 70 caractères)"),
                        "summary" to Schema.string(description = "Conseil actionnable personnalisé en français (2 phrases max)"),
                        "potentialMonthlySavings" to Schema.double(description = "Économie mensuelle estimée positive"),
                        "categoryId" to Schema.enumeration(
                            values = ExpenseCategory.entries.map { it.id },
                            description = "Identifiant de la catégorie concernée"
                        )
                    )
                ),
                description = "Liste de 3 à 4 conseils d'épargne personnalisés pour la semaine"
            )
        )
    )

    private fun tipsConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = tipsSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun chatConfig(level: ThinkingLevel) = generationConfig {
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val coachSystemInstruction = content {
        text(
            "Tu es ÉpargneZen, un coach financier personnel bienveillant, concret et pragmatique. " +
                "Tu réponds toujours en français clair, concis et encourageant, sans jargon inutile. " +
                "Appuie tes recommandations sur les montants réels fournis par l'utilisateur."
        )
    }

    private val primaryTipsModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = tipsConfig(ThinkingLevel.LOW),
            systemInstruction = coachSystemInstruction
        )
    }

    private val fallbackTipsModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = tipsConfig(ThinkingLevel.MINIMAL),
            systemInstruction = coachSystemInstruction
        )
    }

    private val primaryChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = chatConfig(ThinkingLevel.LOW),
            systemInstruction = coachSystemInstruction
        )
    }

    private val fallbackChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = chatConfig(ThinkingLevel.MINIMAL),
            systemInstruction = coachSystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    override suspend fun generateWeeklyTips(
        monthlyIncome: Double,
        monthlyExpenses: Double,
        categoryTotals: List<CategoryBreakdown>,
        vaultTotal: Double,
        currency: String
    ): Result<List<FsCoachTip>> {
        return try {
            val weekLabel = "Sem. " + SimpleDateFormat("w", Locale.FRANCE).format(Date())
            val summaryLines = if (categoryTotals.isEmpty()) {
                "Aucune dépense enregistrée ce mois-ci."
            } else {
                categoryTotals.joinToString("\n") { item ->
                    val limitTxt = item.budgetLimit?.let { " (budget ${formatMoney(it, currency)})" } ?: ""
                    "- ${item.category.id} (${item.category.label}): ${formatMoney(item.total, currency)} (${item.percentage.toInt()} %)$limitTxt"
                }
            }
            val prompt = """
                Analyse ces finances mensuelles et génère 3 à 4 conseils d'épargne concrets pour la semaine ($weekLabel).
                Revenus du mois : ${formatMoney(monthlyIncome, currency)}
                Dépenses du mois : ${formatMoney(monthlyExpenses, currency)}
                Épargne nette du mois : ${formatMoney(monthlyIncome - monthlyExpenses, currency)}
                Solde du coffre virtuel (arrondis auto) : ${formatMoney(vaultTotal, currency)}
                Répartition des dépenses par catégorie :
                $summaryLines
            """.trimIndent()

            val rawJson = runWithFallback(primaryTipsModel, fallbackTipsModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Le modèle IA a renvoyé une réponse vide."))
            }

            val root = JSONObject(rawJson)
            val array = root.getJSONArray("tips")
            val parsed = (0 until array.length()).map { idx ->
                val obj = array.getJSONObject(idx)
                FsCoachTip(
                    weekLabel = weekLabel,
                    title = obj.getString("title").take(120),
                    summary = obj.getString("summary").take(800),
                    potentialMonthlySavings = obj.optDouble("potentialMonthlySavings", 0.0).coerceIn(0.0, 1_000_000.0),
                    categoryId = ExpenseCategory.fromId(obj.optString("categoryId", "other")).id
                )
            }
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Weekly tips generation timed out", e)
            Result.failure(Exception("Délai dépassé pour l'analyse IA. Réessayez dans un instant."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to generate weekly tips with Firebase AI Logic", e)
            Result.failure(e)
        }
    }

    override suspend fun askFinancialCoachStream(
        question: String,
        monthlyIncome: Double,
        monthlyExpenses: Double,
        categoryTotals: List<CategoryBreakdown>,
        vaultTotal: Double,
        currency: String,
        onPartial: (String) -> Unit
    ): Result<String> {
        return try {
            val topSummary = categoryTotals.take(5).joinToString(", ") {
                "${it.category.label}: ${formatMoney(it.total, currency)}"
            }.ifBlank { "aucune dépense enregistrée" }
            val prompt = """
                Contexte financier de l'utilisateur :
                - Revenus du mois : ${formatMoney(monthlyIncome, currency)}
                - Dépenses du mois : ${formatMoney(monthlyExpenses, currency)}
                - Épargne nette : ${formatMoney(monthlyIncome - monthlyExpenses, currency)}
                - Coffre virtuel (arrondis) : ${formatMoney(vaultTotal, currency)}
                - Principales catégories : $topSummary

                Question de l'utilisateur : $question
                Réponds de façon concise (3 à 5 phrases maximum) et concrète en français.
            """.trimIndent()

            val fullText = runWithFallback(primaryChatModel, fallbackChatModel) { model ->
                val accumulated = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onPartial(accumulated.toString())
                    }
                }
                accumulated.toString()
            }

            if (fullText.isBlank()) {
                Result.failure(IllegalStateException("Le coach IA a renvoyé une réponse vide."))
            } else {
                Result.success(fullText)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Coach chat timed out", e)
            Result.failure(Exception("La réponse du coach IA a expiré. Veuillez réessayer."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Coach chat failed", e)
            Result.failure(e)
        }
    }
}
