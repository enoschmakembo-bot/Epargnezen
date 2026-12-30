package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import java.util.Calendar

@Database(
    entities = [
        TransactionEntity::class,
        BudgetEntity::class,
        VaultEntryEntity::class,
        SavingsGoalEntity::class,
        CoachTipEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class FinanceDatabase : RoomDatabase() {
    abstract fun financeDao(): FinanceDao

    companion object {
        @Volatile
        private var INSTANCE: FinanceDatabase? = null

        fun getInstance(context: Context): FinanceDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FinanceDatabase::class.java,
                    "epargne_zen.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

object SampleDataFactory {
    private fun daysAgo(days: Int, hour: Int = 12, minute: Int = 0): Long {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -days)
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun monthDay(monthsAgo: Int, day: Int): Long {
        val cal = Calendar.getInstance()
        cal.add(Calendar.MONTH, -monthsAgo)
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        cal.set(Calendar.DAY_OF_MONTH, day.coerceAtMost(maxDay))
        cal.set(Calendar.HOUR_OF_DAY, 11)
        cal.set(Calendar.MINUTE, 30)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun defaultBudgets(): List<BudgetEntity> = ExpenseCategory.entries
        .filter { it != ExpenseCategory.OTHER }
        .map { cat ->
            BudgetEntity(
                categoryId = cat.id,
                monthlyLimit = cat.defaultBudget,
                alertThresholdPercent = 80
            )
        }

    fun sampleTransactions(roundUpStep: Double = 1.0): List<TransactionEntity> {
        val currentMonthMaxDay = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
        fun thisMonth(day: Int): Long {
            val safeDay = day.coerceAtMost(currentMonthMaxDay.coerceAtLeast(1))
            return monthDay(0, safeDay)
        }

        val rawExpenses = listOf(
            // Current month transactions
            Triple("Loyer appartement", 880.00, ExpenseCategory.HOUSING) to thisMonth(1),
            Triple("Courses Biocoop", 94.35, ExpenseCategory.GROCERIES) to thisMonth(2),
            Triple("Abonnement Fibre & Mobile", 39.99, ExpenseCategory.SUBSCRIPTIONS) to thisMonth(3),
            Triple("Pass Navigo mensuel", 86.40, ExpenseCategory.TRANSPORT) to thisMonth(3),
            Triple("Bistro du Marché", 58.60, ExpenseCategory.DINING) to thisMonth(5),
            Triple("Cinéma & Pop-corn", 27.50, ExpenseCategory.LEISURE) to thisMonth(6),
            Triple("Pharmacie Centrale", 32.40, ExpenseCategory.HEALTH) to thisMonth(7),
            Triple("Carrefour Market", 118.25, ExpenseCategory.GROCERIES) to thisMonth(9),
            Triple("Dîner italien", 74.80, ExpenseCategory.DINING) to thisMonth(11),
            Triple("Baskets sport", 89.90, ExpenseCategory.SHOPPING) to thisMonth(12),
            Triple("Streaming musique & vidéo", 22.98, ExpenseCategory.SUBSCRIPTIONS) to thisMonth(13),
            Triple("Déjeuner entre collègues", 31.20, ExpenseCategory.DINING) to thisMonth(14),
            Triple("Boulangerie & Café", 14.35, ExpenseCategory.GROCERIES) to daysAgo(3),
            Triple("Brunch dimanche", 42.50, ExpenseCategory.DINING) to daysAgo(2),
            Triple("Essence & Parking", 46.80, ExpenseCategory.TRANSPORT) to daysAgo(1),
            Triple("Courses fraîches", 72.15, ExpenseCategory.GROCERIES) to daysAgo(0, 10, 15),

            // Last month
            Triple("Loyer appartement", 880.00, ExpenseCategory.HOUSING) to monthDay(1, 1),
            Triple("Courses mensuelles", 345.60, ExpenseCategory.GROCERIES) to monthDay(1, 8),
            Triple("Restaurants & sorties", 162.40, ExpenseCategory.DINING) to monthDay(1, 14),
            Triple("Transport mensuel", 112.00, ExpenseCategory.TRANSPORT) to monthDay(1, 18),
            Triple("Vêtements & déco", 140.50, ExpenseCategory.SHOPPING) to monthDay(1, 21),
            Triple("Abonnements divers", 62.97, ExpenseCategory.SUBSCRIPTIONS) to monthDay(1, 23),
            Triple("Loisirs & sport", 95.00, ExpenseCategory.LEISURE) to monthDay(1, 25),

            // 2 months ago
            Triple("Loyer appartement", 880.00, ExpenseCategory.HOUSING) to monthDay(2, 1),
            Triple("Courses alimentaires", 378.40, ExpenseCategory.GROCERIES) to monthDay(2, 10),
            Triple("Restaurants", 145.20, ExpenseCategory.DINING) to monthDay(2, 16),
            Triple("Transport", 104.50, ExpenseCategory.TRANSPORT) to monthDay(2, 19),
            Triple("Santé & optique", 78.00, ExpenseCategory.HEALTH) to monthDay(2, 22),
            Triple("Loisirs", 120.00, ExpenseCategory.LEISURE) to monthDay(2, 26),

            // 3 months ago
            Triple("Loyer appartement", 880.00, ExpenseCategory.HOUSING) to monthDay(3, 1),
            Triple("Courses", 360.90, ExpenseCategory.GROCERIES) to monthDay(3, 9),
            Triple("Restaurants & café", 198.30, ExpenseCategory.DINING) to monthDay(3, 15),
            Triple("Transport", 96.40, ExpenseCategory.TRANSPORT) to monthDay(3, 19),
            Triple("Shopping", 155.00, ExpenseCategory.SHOPPING) to monthDay(3, 24),
            Triple("Abonnements", 62.97, ExpenseCategory.SUBSCRIPTIONS) to monthDay(3, 26)
        )

        val incomes = listOf(
            TransactionEntity(
                title = "Salaire net",
                amount = 2680.00,
                type = TransactionType.INCOME.name,
                categoryId = IncomeCategory.SALARY.id,
                note = "Virement mensuel",
                dateMillis = thisMonth(1)
            ),
            TransactionEntity(
                title = "Mission conseil design",
                amount = 340.00,
                type = TransactionType.INCOME.name,
                categoryId = IncomeCategory.FREELANCE.id,
                note = "Facture #104",
                dateMillis = thisMonth(10)
            ),
            TransactionEntity(
                title = "Salaire net",
                amount = 2680.00,
                type = TransactionType.INCOME.name,
                categoryId = IncomeCategory.SALARY.id,
                dateMillis = monthDay(1, 1)
            ),
            TransactionEntity(
                title = "Dividendes ETF",
                amount = 85.00,
                type = TransactionType.INCOME.name,
                categoryId = IncomeCategory.INVESTMENT.id,
                dateMillis = monthDay(1, 15)
            ),
            TransactionEntity(
                title = "Salaire net",
                amount = 2680.00,
                type = TransactionType.INCOME.name,
                categoryId = IncomeCategory.SALARY.id,
                dateMillis = monthDay(2, 1)
            ),
            TransactionEntity(
                title = "Prime trimestrielle",
                amount = 260.00,
                type = TransactionType.INCOME.name,
                categoryId = IncomeCategory.BONUS.id,
                dateMillis = monthDay(2, 18)
            ),
            TransactionEntity(
                title = "Salaire net",
                amount = 2620.00,
                type = TransactionType.INCOME.name,
                categoryId = IncomeCategory.SALARY.id,
                dateMillis = monthDay(3, 1)
            )
        )

        val expenses = rawExpenses.map { (info, date) ->
            val (title, amount, category) = info
            val roundUp = computeRoundUp(amount, roundUpStep)
            TransactionEntity(
                title = title,
                amount = amount,
                type = TransactionType.EXPENSE.name,
                categoryId = category.id,
                dateMillis = date,
                roundUpAmount = roundUp
            )
        }

        return (incomes + expenses).sortedByDescending { it.dateMillis }
    }

    fun sampleGoals(): List<SavingsGoalEntity> = listOf(
        SavingsGoalEntity(
            title = "Fonds de sécurité",
            targetAmount = 3000.0,
            savedAmount = 1480.0,
            iconKey = "savings",
            createdAtMillis = daysAgo(45)
        ),
        SavingsGoalEntity(
            title = "Voyage à Lisbonne",
            targetAmount = 1200.0,
            savedAmount = 640.0,
            iconKey = "flight",
            createdAtMillis = daysAgo(25)
        ),
        SavingsGoalEntity(
            title = "Équipement bureau",
            targetAmount = 800.0,
            savedAmount = 310.0,
            iconKey = "school",
            createdAtMillis = daysAgo(10)
        )
    )

    fun sampleManualVaultEntries(): List<VaultEntryEntity> = listOf(
        VaultEntryEntity(
            amount = 150.0,
            source = VaultSource.MANUAL.name,
            description = "Virement d'épargne début de mois",
            dateMillis = daysAgo(14)
        ),
        VaultEntryEntity(
            amount = 80.0,
            source = VaultSource.MANUAL.name,
            description = "Épargne bonus mission freelance",
            dateMillis = daysAgo(6)
        )
    )
}
