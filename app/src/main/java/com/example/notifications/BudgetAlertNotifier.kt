package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.ExpenseCategory
import com.example.data.formatMoney

object BudgetAlertNotifier {
    private const val CHANNEL_ID = "budget_alerts"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Alertes de budget",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerte lorsque vos dépenses approchent ou dépassent votre budget mensuel."
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    fun sendBudgetAlert(
        context: Context,
        category: ExpenseCategory,
        spent: Double,
        limit: Double,
        currency: String,
        isExceeded: Boolean
    ) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val title = if (isExceeded) {
            "Budget dépassé : ${category.label}"
        } else {
            "Alerte budget : ${category.label}"
        }
        val body = if (isExceeded) {
            "Vous avez dépensé ${formatMoney(spent, currency)} sur un plafond de ${formatMoney(limit, currency)}."
        } else {
            "Vous approchez du plafond : ${formatMoney(spent, currency)} / ${formatMoney(limit, currency)}."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(category.ordinal + 2000, notification)
        }
    }
}
