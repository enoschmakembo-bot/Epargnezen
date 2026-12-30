package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.VaultSource
import com.example.data.formatMoney
import com.example.data.goalIconForKey
import com.example.firebase.FsSavingsGoal
import com.example.ui.components.ProgressRing
import com.example.ui.components.SectionCard
import com.example.ui.components.VaultSparkline
import com.example.ui.theme.ChartMint
import com.example.ui.theme.IncomeGreen
import com.example.ui.theme.VaultGold
import com.example.viewmodel.FinanceUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VaultScreen(
    state: FinanceUiState,
    onToggleRoundUp: (Boolean) -> Unit,
    onSelectRoundUpStep: (Double) -> Unit,
    onManualDeposit: (Double, String) -> Unit,
    onCreateGoal: (String, Double, Double, String) -> Unit,
    onContributeGoal: (FsSavingsGoal, Double) -> Unit,
    onDeleteGoal: (FsSavingsGoal) -> Unit,
    modifier: Modifier = Modifier
) {
    val currency = state.settings.currencySymbol
    var showDepositDialog by remember { mutableStateOf(false) }
    var showGoalDialog by remember { mutableStateOf(false) }
    var goalToFund by remember { mutableStateOf<FsSavingsGoal?>(null) }

    val cumulativeVault = remember(state.vaultEntries) {
        var sum = 0.0
        state.vaultEntries.sortedBy { it.dateMillis }.map {
            sum += it.amount
            sum
        }
    }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_vault_hero_1798577321787)
    } else null

    val dateFmt = remember { SimpleDateFormat("d MMM yyyy", Locale.FRANCE) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Coffre d'épargne",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Arrondis automatiques et objectifs",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Hero Banner with generated artwork
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(MaterialTheme.shapes.extraLarge)
            ) {
                AsyncImage(
                    model = R.drawable.img_vault_hero_1798577321787,
                    contentDescription = "Coffre d'épargne virtuel",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xD9082E22),
                                    Color(0x66082E22),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(20.dp)
                ) {
                    Column(
                        modifier = Modifier.align(Alignment.CenterStart),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "SOLDE DU COFFRE",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                        Text(
                            text = formatMoney(state.vaultTotal, currency),
                            style = MaterialTheme.typography.displayMedium,
                            color = Color.White
                        )
                        Text(
                            text = "${state.roundUpCount} arrondis • +${formatMoney(state.roundUpTotal, currency)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = VaultGold
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = { showDepositDialog = true },
                            modifier = Modifier.testTag("vault_deposit_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Déposer")
                        }
                    }
                }
            }
        }

        // Round-Up Automation Controls
        item {
            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Arrondi automatique",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Chaque dépense est arrondie et la différence rejoint ce coffre.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.settings.roundUpEnabled,
                            onCheckedChange = onToggleRoundUp,
                            modifier = Modifier.testTag("round_up_toggle")
                        )
                    }

                    val steps = listOf(1.0, 5.0, 10.0)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        steps.forEachIndexed { idx, step ->
                            SegmentedButton(
                                selected = state.settings.roundUpStep == step,
                                onClick = { onSelectRoundUpStep(step) },
                                enabled = state.settings.roundUpEnabled,
                                shape = SegmentedButtonDefaults.itemShape(idx, steps.size)
                            ) {
                                Text("Palier ${step.toInt()} $currency")
                            }
                        }
                    }

                    // Mini sparkline showing vault momentum
                    if (cumulativeVault.size >= 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Projection annuelle estimée",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val projection = (state.roundUpTotal * 6.0).coerceAtLeast(state.settings.roundUpStep * 120)
                                Text(
                                    text = formatMoney(projection, currency) + " / an",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = IncomeGreen
                                )
                            }
                            VaultSparkline(
                                values = cumulativeVault,
                                modifier = Modifier
                                    .width(120.dp)
                                    .height(40.dp)
                            )
                        }
                    }
                }
            }
        }

        // Savings Goals
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Mes objectifs",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                OutlinedButton(
                    onClick = { showGoalDialog = true },
                    modifier = Modifier.testTag("add_goal_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Nouvel objectif")
                }
            }
        }

        items(state.savingsGoals, key = { "goal_${it.id}" }) { goal ->
            val progress = if (goal.targetAmount > 0.0) (goal.savedAmount / goal.targetAmount).toFloat() else 0f
            SectionCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ProgressRing(
                        progress = progress,
                        color = ChartMint,
                        size = 58.dp
                    ) {
                        Icon(
                            imageVector = goalIconForKey(goal.iconKey),
                            contentDescription = goal.title,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = goal.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${formatMoney(goal.savedAmount, currency)} / ${formatMoney(goal.targetAmount, currency)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${(progress * 100).toInt().coerceAtMost(100)} % atteint",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = IncomeGreen
                        )
                    }
                    Row {
                        IconButton(onClick = { goalToFund = goal }) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Alimenter ${goal.title}",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = { onDeleteGoal(goal) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Supprimer ${goal.title}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Vault Activity Ledger
        item {
            SectionCard {
                Column {
                    Text(
                        text = "Historique du coffre",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                    if (state.vaultEntries.isEmpty()) {
                        Text(
                            text = "Les arrondis de vos futures dépenses apparaîtront ici.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.vaultEntries.take(15).forEachIndexed { idx, entry ->
                            val isRoundUp = entry.source == VaultSource.ROUND_UP.name
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background((if (isRoundUp) VaultGold else IncomeGreen).copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isRoundUp) Icons.Rounded.AutoAwesome else Icons.Rounded.Savings,
                                        contentDescription = null,
                                        tint = if (isRoundUp) VaultGold else IncomeGreen,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = dateFmt.format(Date(entry.dateMillis)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "+${formatMoney(entry.amount, currency)}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = IncomeGreen
                                )
                            }
                            if (idx < state.vaultEntries.take(15).lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDepositDialog) {
        AmountDialog(
            title = "Déposer dans le coffre",
            currency = currency,
            showDescription = true,
            onDismiss = { showDepositDialog = false },
            onConfirm = { amount, desc ->
                onManualDeposit(amount, desc)
                showDepositDialog = false
            }
        )
    }

    if (goalToFund != null) {
        val g = goalToFund!!
        AmountDialog(
            title = "Alimenter « ${g.title} »",
            currency = currency,
            showDescription = false,
            onDismiss = { goalToFund = null },
            onConfirm = { amount, _ ->
                onContributeGoal(g, amount)
                goalToFund = null
            }
        )
    }

    if (showGoalDialog) {
        CreateGoalDialog(
            currency = currency,
            onDismiss = { showGoalDialog = false },
            onConfirm = { title, target, initial, iconKey ->
                onCreateGoal(title, target, initial, iconKey)
                showGoalDialog = false
            }
        )
    }
}

@Composable
private fun AmountDialog(
    title: String,
    currency: String,
    showDescription: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Double, String) -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Montant ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (showDescription) {
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Note facultative") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = amountText.replace(",", ".").toDoubleOrNull() ?: 0.0
                    if (value > 0.0) onConfirm(value, description)
                }
            ) { Text("Confirmer") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}

@Composable
private fun CreateGoalDialog(
    currency: String,
    onDismiss: () -> Unit,
    onConfirm: (String, Double, Double, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var targetText by remember { mutableStateOf("") }
    var initialText by remember { mutableStateOf("") }
    var iconKey by remember { mutableStateOf("savings") }
    val options = listOf(
        "savings" to "Épargne",
        "flight" to "Voyage",
        "home" to "Maison",
        "car" to "Auto",
        "school" to "Projet"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nouvel objectif") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nom de l'objectif") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it },
                    label = { Text("Montant cible ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = initialText,
                    onValueChange = { initialText = it },
                    label = { Text("Déjà épargné ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    options.take(3).forEach { (key, label) ->
                        FilterChip(
                            selected = iconKey == key,
                            onClick = { iconKey = key },
                            label = { Text(label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = targetText.replace(",", ".").toDoubleOrNull() ?: 0.0
                    val initial = initialText.replace(",", ".").toDoubleOrNull() ?: 0.0
                    if (title.isNotBlank() && target > 0.0) {
                        onConfirm(title, target, initial, iconKey)
                    }
                }
            ) { Text("Créer") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}
