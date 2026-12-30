package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.TransactionType
import com.example.firebase.FsTransaction
import com.example.security.BiometricHelper
import com.example.security.BiometricStatus
import com.example.security.findFragmentActivity
import com.example.ui.components.AddEditTransactionSheet
import com.example.ui.screens.CoachScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.LockScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TransactionsScreen
import com.example.ui.screens.VaultScreen
import com.example.viewmodel.FinanceViewModel
import com.example.viewmodel.UiEvent
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

enum class AppTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DASHBOARD("dashboard", "Accueil", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    TRANSACTIONS("transactions", "Opérations", Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong),
    VAULT("vault", "Coffre", Icons.Rounded.Savings, Icons.Outlined.Savings),
    COACH("coach", "Coach", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    SETTINGS("settings", "Sécurité", Icons.Rounded.Shield, Icons.Outlined.Shield)
}

@Composable
fun MainApp(
    userId: String,
    userEmail: String?,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    val app = remember(context) { context.applicationContext as android.app.Application }
    val firestore = remember(context) {
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    }
    val viewModel: FinanceViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer { FinanceViewModel(app, userId, firestore) }
        }
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableStateOf(AppTab.DASHBOARD) }
    var showAddSheet by remember { mutableStateOf(false) }
    var sheetInitialType by remember { mutableStateOf(TransactionType.EXPENSE) }
    var editingTransaction by remember { mutableStateOf<FsTransaction?>(null) }
    var lockError by remember { mutableStateOf<String?>(null) }

    // PDF CreateDocument launcher (zero storage permissions!)
    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            viewModel.exportPdfToUri(uri)
        }
    }

    // Android 13+ notification permission launcher for budget alerts
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setBudgetAlertsEnabled(true)
        } else {
            viewModel.setBudgetAlertsEnabled(false)
            scope.launch {
                snackbarHostState.showSnackbar("Permission de notification refusée.")
            }
        }
    }

    fun triggerBiometricPrompt(onAuthenticated: () -> Unit, isTestOnly: Boolean = false) {
        val status = BiometricHelper.checkStatus(context)
        if (activity == null || status == BiometricStatus.UNAVAILABLE) {
            val msg = "Biométrie indisponible sur cet appareil."
            lockError = msg
            if (!isTestOnly) {
                // Avoid locking user out permanently on emulators without biometric hardware
                onAuthenticated()
            }
            scope.launch { snackbarHostState.showSnackbar(msg) }
            return
        }
        BiometricHelper.authenticate(
            activity = activity,
            title = if (isTestOnly) "Vérifier votre empreinte" else "Déverrouiller ÉpargneZen",
            subtitle = "Authentifiez-vous par empreinte ou code de l'appareil",
            onSuccess = {
                lockError = null
                onAuthenticated()
            },
            onError = { err ->
                lockError = err
                if (isTestOnly) {
                    scope.launch { snackbarHostState.showSnackbar("Échec : $err") }
                }
            }
        )
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.text)
                is UiEvent.ShareIntent -> {
                    val chooser = Intent.createChooser(event.intent, "Partager le bilan PDF")
                    runCatching { context.startActivity(chooser) }
                }
            }
        }
    }

    // Auto-launch prompt when locked
    LaunchedEffect(state.isLocked) {
        if (state.isLocked) {
            triggerBiometricPrompt(onAuthenticated = { viewModel.unlockApp() })
        }
    }

    // Return to Dashboard on back press from secondary tabs
    BackHandler(enabled = !state.isLocked && currentTab != AppTab.DASHBOARD) {
        currentTab = AppTab.DASHBOARD
    }

    if (state.isLocked) {
        LockScreen(
            errorMessage = lockError,
            onUnlockClick = {
                triggerBiometricPrompt(onAuthenticated = { viewModel.unlockApp() })
            }
        )
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (currentTab == AppTab.DASHBOARD || currentTab == AppTab.TRANSACTIONS) {
                    FloatingActionButton(
                        onClick = {
                            editingTransaction = null
                            sheetInitialType = TransactionType.EXPENSE
                            showAddSheet = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_add_transaction")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Ajouter une opération"
                        )
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(modifier = Modifier.widthIn(max = 720.dp)) {
                        Crossfade(targetState = currentTab, label = "tab_crossfade") { tab ->
                            when (tab) {
                                AppTab.DASHBOARD -> DashboardScreen(
                                    state = state,
                                    onAddTransaction = { type ->
                                        editingTransaction = null
                                        sheetInitialType = type
                                        showAddSheet = true
                                    },
                                    onEditTransaction = { tx ->
                                        editingTransaction = tx
                                        showAddSheet = true
                                    },
                                    onOpenTransactions = { currentTab = AppTab.TRANSACTIONS },
                                    onOpenVault = { currentTab = AppTab.VAULT },
                                    onOpenCoachBudgets = { currentTab = AppTab.COACH },
                                    onExportPdf = { viewModel.exportAndSharePdf() },
                                    onLockApp = { viewModel.lockAppNow() }
                                )

                                AppTab.TRANSACTIONS -> TransactionsScreen(
                                    state = state,
                                    onEditTransaction = { tx ->
                                        editingTransaction = tx
                                        showAddSheet = true
                                    },
                                    onDeleteTransaction = { id -> viewModel.deleteTransaction(id) }
                                )

                                AppTab.VAULT -> VaultScreen(
                                    state = state,
                                    onToggleRoundUp = { viewModel.setRoundUpEnabled(it) },
                                    onSelectRoundUpStep = { viewModel.setRoundUpStep(it) },
                                    onManualDeposit = { amount, desc -> viewModel.addManualVaultDeposit(amount, desc) },
                                    onCreateGoal = { title, target, initial, icon ->
                                        viewModel.addSavingsGoal(title, target, initial, icon)
                                    },
                                    onContributeGoal = { goal, amount -> viewModel.contributeToGoal(goal, amount) },
                                    onDeleteGoal = { goal -> viewModel.deleteGoal(goal) }
                                )

                                AppTab.COACH -> CoachScreen(
                                    state = state,
                                    onRefreshWeeklyTips = { viewModel.refreshWeeklyCoachTips() },
                                    onAskCoach = { q -> viewModel.sendCoachMessage(q) },
                                    onSaveBudget = { cat, limit, threshold ->
                                        viewModel.saveBudget(cat, limit, threshold)
                                    }
                                )

                                AppTab.SETTINGS -> SettingsScreen(
                                    state = state,
                                    userEmail = userEmail,
                                    onSignOut = onSignOut,
                                    onToggleBiometric = { enabled ->
                                        if (enabled) {
                                            val status = BiometricHelper.checkStatus(context)
                                            if (status == BiometricStatus.UNAVAILABLE) {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Authentification biométrique non disponible sur cet appareil.")
                                                }
                                            } else {
                                                triggerBiometricPrompt(
                                                    onAuthenticated = { viewModel.setBiometricEnabled(true) },
                                                    isTestOnly = true
                                                )
                                            }
                                        } else {
                                            viewModel.setBiometricEnabled(false)
                                        }
                                    },
                                    onTestBiometric = {
                                        triggerBiometricPrompt(
                                            onAuthenticated = {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Empreinte vérifiée avec succès.")
                                                }
                                            },
                                            isTestOnly = true
                                        )
                                    },
                                    onLockNow = { viewModel.lockAppNow() },
                                    onSharePdf = { viewModel.exportAndSharePdf() },
                                    onSavePdfToDevice = {
                                        savePdfLauncher.launch(viewModel.suggestedPdfFilename())
                                    },
                                    onToggleBudgetAlerts = { enable ->
                                        if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.POST_NOTIFICATIONS
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (granted) {
                                                viewModel.setBudgetAlertsEnabled(true)
                                            } else {
                                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                        } else {
                                            viewModel.setBudgetAlertsEnabled(enable)
                                        }
                                    },
                                    onSelectCurrency = { viewModel.setCurrencySymbol(it) },
                                    onUpdateSavingsTarget = { viewModel.setMonthlySavingsTarget(it) },
                                    onLoadSampleData = { viewModel.loadSampleData() },
                                    onClearAllData = { viewModel.clearAllData() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        val currentTx = editingTransaction
        AddEditTransactionSheet(
            initialType = sheetInitialType,
            existing = currentTx,
            currency = state.settings.currencySymbol,
            roundUpEnabled = state.settings.roundUpEnabled,
            roundUpStep = state.settings.roundUpStep,
            onDismiss = {
                showAddSheet = false
                editingTransaction = null
            },
            onSave = { title, amount, type, categoryId, note, dateMillis ->
                if (currentTx == null) {
                    viewModel.addTransaction(title, amount, type, categoryId, note, dateMillis)
                } else {
                    viewModel.updateTransaction(currentTx, title, amount, type, categoryId, note, dateMillis)
                }
                showAddSheet = false
                editingTransaction = null
            },
            onDelete = if (currentTx != null) {
                {
                    viewModel.deleteTransaction(currentTx.id)
                    showAddSheet = false
                    editingTransaction = null
                }
            } else null
        )
    }
}
