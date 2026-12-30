package com.example.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.ChartIndigo
import com.example.ui.theme.ChartMint
import com.example.ui.theme.ChartOlive
import com.example.ui.theme.ChartPlum
import com.example.ui.theme.ChartSlate
import com.example.ui.theme.ChartTeal
import com.example.ui.theme.ChartTerracotta
import com.example.ui.theme.VaultGold
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil

enum class TransactionType(val label: String) {
    EXPENSE("Dépense"),
    INCOME("Revenu")
}

enum class VaultSource(val label: String) {
    ROUND_UP("Arrondi automatique"),
    MANUAL("Dépôt manuel"),
    GOAL_TRANSFER("Versement objectif")
}

enum class ExpenseCategory(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val color: Color,
    val defaultBudget: Double
) {
    GROCERIES("groceries", "Courses", Icons.Rounded.ShoppingCart, ChartMint, 420.0),
    DINING("dining", "Restaurants", Icons.Rounded.Restaurant, ChartTerracotta, 180.0),
    HOUSING("housing", "Logement", Icons.Rounded.Home, ChartIndigo, 950.0),
    TRANSPORT("transport", "Transport", Icons.Rounded.DirectionsCar, ChartTeal, 140.0),
    LEISURE("leisure", "Loisirs", Icons.Rounded.Movie, ChartPlum, 150.0),
    SHOPPING("shopping", "Shopping", Icons.Rounded.ShoppingBag, VaultGold, 160.0),
    SUBSCRIPTIONS("subscriptions", "Abonnements", Icons.Rounded.Subscriptions, ChartSlate, 65.0),
    HEALTH("health", "Santé", Icons.Rounded.LocalHospital, ChartOlive, 90.0),
    OTHER("other", "Autre", Icons.Rounded.MoreHoriz, Color(0xFF7D8C85), 100.0);

    companion object {
        fun fromId(id: String): ExpenseCategory =
            entries.firstOrNull { it.id == id } ?: OTHER
    }
}

enum class IncomeCategory(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val color: Color
) {
    SALARY("salary", "Salaire", Icons.Rounded.Work, ChartMint),
    FREELANCE("freelance", "Freelance", Icons.Rounded.AccountBalanceWallet, ChartTeal),
    INVESTMENT("investment", "Investissements", Icons.Rounded.TrendingUp, VaultGold),
    BONUS("bonus", "Prime / Cadeau", Icons.Rounded.CardGiftcard, ChartIndigo),
    OTHER_INCOME("other_income", "Autre revenu", Icons.Rounded.Bolt, ChartOlive);

    companion object {
        fun fromId(id: String): IncomeCategory =
            entries.firstOrNull { it.id == id } ?: OTHER_INCOME
    }
}

fun categoryLabel(categoryId: String, type: TransactionType): String {
    return if (type == TransactionType.EXPENSE) {
        ExpenseCategory.fromId(categoryId).label
    } else {
        IncomeCategory.fromId(categoryId).label
    }
}

fun categoryIcon(categoryId: String, type: TransactionType): ImageVector {
    return if (type == TransactionType.EXPENSE) {
        ExpenseCategory.fromId(categoryId).icon
    } else {
        IncomeCategory.fromId(categoryId).icon
    }
}

fun categoryColor(categoryId: String, type: TransactionType): Color {
    return if (type == TransactionType.EXPENSE) {
        ExpenseCategory.fromId(categoryId).color
    } else {
        IncomeCategory.fromId(categoryId).color
    }
}

fun goalIconForKey(key: String): ImageVector = when (key) {
    "flight" -> Icons.Rounded.Flight
    "home" -> Icons.Rounded.Home
    "school" -> Icons.Rounded.School
    "car" -> Icons.Rounded.DirectionsCar
    else -> Icons.Rounded.Savings
}

/**
 * Calculates the automatic round-up difference for an expense amount.
 * E.g. step = 1.0, amount = 14.35 -> 0.65
 * E.g. step = 5.0, amount = 12.20 -> 2.80
 * E.g. step = 10.0, amount = 43.00 -> 7.00
 * If already an exact multiple of step, returns 0.0.
 */
fun computeRoundUp(amount: Double, step: Double): Double {
    if (amount <= 0.0 || step <= 0.0) return 0.0
    val rounded = ceil(amount / step) * step
    val diff = ((rounded - amount) * 100.0).toLong() / 100.0
    return if (diff < 0.01) 0.0 else diff
}

fun formatMoney(amount: Double, currency: String = "€", showSign: Boolean = false): String {
    val nf = NumberFormat.getNumberInstance(Locale.FRANCE).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    val absFormatted = nf.format(kotlin.math.abs(amount))
    val sign = when {
        amount < -0.004 -> "-"
        showSign && amount > 0.004 -> "+"
        else -> ""
    }
    return "$sign$absFormatted $currency"
}

fun formatMoneyCompact(amount: Double, currency: String = "€"): String {
    val abs = kotlin.math.abs(amount)
    val nf = NumberFormat.getNumberInstance(Locale.FRANCE).apply {
        minimumFractionDigits = if (abs % 1.0 < 0.01) 0 else 1
        maximumFractionDigits = if (abs >= 100) 0 else 1
    }
    val sign = if (amount < -0.004) "-" else ""
    return "$sign${nf.format(abs)} $currency"
}

data class CategoryBreakdown(
    val category: ExpenseCategory,
    val total: Double,
    val percentage: Float,
    val budgetLimit: Double?,
    val alertThresholdPercent: Int
) {
    val budgetRatio: Float
        get() = if (budgetLimit != null && budgetLimit > 0.0) {
            (total / budgetLimit).toFloat()
        } else 0f

    val isWarning: Boolean
        get() = budgetLimit != null && budgetLimit > 0.0 &&
            budgetRatio * 100f >= alertThresholdPercent && budgetRatio <= 1f

    val isExceeded: Boolean
        get() = budgetLimit != null && budgetLimit > 0.0 && budgetRatio > 1f
}

data class MonthlyFlowPoint(
    val monthLabel: String,
    val income: Double,
    val expense: Double
) {
    val netSavings: Double get() = income - expense
}

data class SavingsCurvePoint(
    val label: String,
    val cumulativeSavings: Double
)

data class CoachChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val isPlaceholder: Boolean = false
)

data class BudgetAlertItem(
    val category: ExpenseCategory,
    val spent: Double,
    val limit: Double,
    val isExceeded: Boolean
) {
    val ratioPercent: Int get() = if (limit > 0.0) ((spent / limit) * 100.0).toInt() else 0
}
