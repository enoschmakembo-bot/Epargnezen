package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "epargnezen_prefs")

data class UserSettings(
    val biometricEnabled: Boolean = false,
    val roundUpEnabled: Boolean = true,
    val roundUpStep: Double = 1.0,
    val currencySymbol: String = "€",
    val monthlySavingsTarget: Double = 550.0,
    val budgetAlertsEnabled: Boolean = true,
    val initialSeedDone: Boolean = false
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val ROUND_UP_ENABLED = booleanPreferencesKey("round_up_enabled")
        val ROUND_UP_STEP = doublePreferencesKey("round_up_step")
        val CURRENCY_SYMBOL = stringPreferencesKey("currency_symbol")
        val MONTHLY_SAVINGS_TARGET = doublePreferencesKey("monthly_savings_target")
        val BUDGET_ALERTS_ENABLED = booleanPreferencesKey("budget_alerts_enabled")
        val INITIAL_SEED_DONE = booleanPreferencesKey("initial_seed_done")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            roundUpEnabled = prefs[Keys.ROUND_UP_ENABLED] ?: true,
            roundUpStep = prefs[Keys.ROUND_UP_STEP] ?: 1.0,
            currencySymbol = prefs[Keys.CURRENCY_SYMBOL] ?: "€",
            monthlySavingsTarget = prefs[Keys.MONTHLY_SAVINGS_TARGET] ?: 550.0,
            budgetAlertsEnabled = prefs[Keys.BUDGET_ALERTS_ENABLED] ?: true,
            initialSeedDone = prefs[Keys.INITIAL_SEED_DONE] ?: false
        )
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setRoundUpEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ROUND_UP_ENABLED] = enabled }
    }

    suspend fun setRoundUpStep(step: Double) {
        context.dataStore.edit { it[Keys.ROUND_UP_STEP] = step }
    }

    suspend fun setCurrencySymbol(symbol: String) {
        context.dataStore.edit { it[Keys.CURRENCY_SYMBOL] = symbol }
    }

    suspend fun setMonthlySavingsTarget(target: Double) {
        context.dataStore.edit { it[Keys.MONTHLY_SAVINGS_TARGET] = target }
    }

    suspend fun setBudgetAlertsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BUDGET_ALERTS_ENABLED] = enabled }
    }

    suspend fun markInitialSeedDone() {
        context.dataStore.edit { it[Keys.INITIAL_SEED_DONE] = true }
    }
}
