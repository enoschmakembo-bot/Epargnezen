package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Clean abstraction for the intelligent financial assistant & weekly savings coach.
 * Since Firebase setup was declined in this session, [PlaceholderAiRepository] supplies
 * clearly labeled sample responses. Once Firebase AI Logic is enabled, this interface can
 * be backed by Gemini via Firebase.ai without modifying ViewModels or UI.
 */
interface AiRepository {
    val isUsingPlaceholder: Boolean

    suspend fun generateWeeklyTips(
        monthlyIncome: Double,
        monthlyExpenses: Double,
        categoryTotals: List<CategoryBreakdown>,
        vaultTotal: Double,
        currency: String
    ): List<CoachTipEntity>

    suspend fun askFinancialCoach(
        question: String,
        monthlyIncome: Double,
        monthlyExpenses: Double,
        topCategory: CategoryBreakdown?,
        vaultTotal: Double,
        currency: String
    ): CoachReply
}

data class CoachReply(
    val text: String,
    val isPlaceholder: Boolean
)

class PlaceholderAiRepository : AiRepository {
    override val isUsingPlaceholder: Boolean = true

    override suspend fun generateWeeklyTips(
        monthlyIncome: Double,
        monthlyExpenses: Double,
        categoryTotals: List<CategoryBreakdown>,
        vaultTotal: Double,
        currency: String
    ): List<CoachTipEntity> {
        val weekLabel = "Sem. " + SimpleDateFormat("w", Locale.FRANCE).format(Date())
        val now = System.currentTimeMillis()
        val topExpense = categoryTotals.firstOrNull { it.category != ExpenseCategory.HOUSING }
        val exceeded = categoryTotals.firstOrNull { it.isExceeded }
        val diningTotal = categoryTotals.firstOrNull { it.category == ExpenseCategory.DINING }?.total ?: 0.0
        val subsTotal = categoryTotals.firstOrNull { it.category == ExpenseCategory.SUBSCRIPTIONS }?.total ?: 0.0

        val tips = mutableListOf<CoachTipEntity>()

        if (exceeded != null) {
            val overrun = (exceeded.total - (exceeded.budgetLimit ?: exceeded.total)).coerceAtLeast(0.0)
            tips.add(
                CoachTipEntity(
                    weekLabel = weekLabel,
                    title = "Maîtriser le budget ${exceeded.category.label}",
                    summary = "[Exemple] Vous dépassez votre plafond ${exceeded.category.label.lowercase()} de ${formatMoney(overrun, currency)}. Privilégier 2 repas préparés maison cette semaine pourrait rééquilibrer la tendance.",
                    potentialMonthlySavings = (overrun + 25.0).coerceAtLeast(30.0),
                    categoryId = exceeded.category.id,
                    isSamplePlaceholder = true,
                    createdAtMillis = now
                )
            )
        }

        if (topExpense != null) {
            tips.add(
                CoachTipEntity(
                    weekLabel = weekLabel,
                    title = "Optimiser vos dépenses « ${topExpense.category.label} »",
                    summary = "[Exemple] ${topExpense.category.label} représente ${topExpense.percentage.toInt()} % de vos dépenses mensuelles (${formatMoney(topExpense.total, currency)}). Une réduction cible de 12 % libérerait de la marge pour votre coffre.",
                    potentialMonthlySavings = (topExpense.total * 0.12).coerceAtLeast(20.0),
                    categoryId = topExpense.category.id,
                    isSamplePlaceholder = true,
                    createdAtMillis = now - 1000
                )
            )
        }

        tips.add(
            CoachTipEntity(
                weekLabel = weekLabel,
                title = "Audit des abonnements récurrents",
                summary = "[Exemple] Vos abonnements pèsent ${formatMoney(subsTotal, currency)}/mois. Regrouper ou suspendre un service peu utilisé est le levier le plus rapide sans perte de confort.",
                potentialMonthlySavings = (subsTotal * 0.30).coerceAtLeast(12.0),
                categoryId = ExpenseCategory.SUBSCRIPTIONS.id,
                isSamplePlaceholder = true,
                createdAtMillis = now - 2000
            )
        )

        tips.add(
            CoachTipEntity(
                weekLabel = weekLabel,
                title = "Booster l'arrondi automatique",
                summary = "[Exemple] Votre coffre virtuel atteint déjà ${formatMoney(vaultTotal, currency)}. Passer à un arrondi supérieur (ex. 5 $currency) sur vos petits achats (${formatMoney(diningTotal, currency)} en restos) accélère fortement vos objectifs.",
                potentialMonthlySavings = 45.0,
                categoryId = ExpenseCategory.OTHER.id,
                isSamplePlaceholder = true,
                createdAtMillis = now - 3000
            )
        )

        return tips
    }

    override suspend fun askFinancialCoach(
        question: String,
        monthlyIncome: Double,
        monthlyExpenses: Double,
        topCategory: CategoryBreakdown?,
        vaultTotal: Double,
        currency: String
    ): CoachReply {
        val balance = monthlyIncome - monthlyExpenses
        val topLabel = topCategory?.let { "${it.category.label} (${formatMoney(it.total, currency)})" } ?: "vos dépenses courantes"
        val response = buildString {
            append("[Réponse d'exemple — IA Gemini désactivée]\n\n")
            append("D'après votre solde local du mois (${formatMoney(balance, currency)}), ")
            append("votre principal poste variable est $topLabel. ")
            if (balance > 0) {
                val suggested = (balance * 0.35).coerceAtLeast(25.0)
                append("Vous pourriez transférer ${formatMoney(suggested, currency)} vers votre coffre virtuel (actuellement ${formatMoney(vaultTotal, currency)}) tout en gardant une marge de sécurité confortable.")
            } else {
                append("Votre budget est actuellement déficitaire : essayez de geler les achats non essentiels pendant 7 jours et de surveiller la catégorie $topLabel.")
            }
            append("\n\nActivez Firebase AI Logic pour obtenir une analyse personnalisée générée en direct par Gemini.")
        }
        return CoachReply(text = response, isPlaceholder = true)
    }
}
