package com.bumbuhabang.kossaku.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.model.FinancialStatus
import com.bumbuhabang.kossaku.ui.MainActivity

object NotificationHelper {

    private const val CHANNEL_ID = "kossaku_status_channel"
    private const val CHANNEL_NAME = "Peringatan Status Keuangan"
    private const val REMINDER_CHANNEL_ID = "kossaku_daily_reminder"
    private const val REMINDER_CHANNEL_NAME = "Pengingat Catat Pengeluaran"
    private const val NOTIFICATION_ID = 1001
    private const val REMINDER_NOTIFICATION_ID = 1002
    private const val PREFS_NAME = "kossaku_notif_prefs"
    private const val KEY_LAST_STATUS = "last_notified_status"

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val statusChannel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifikasi peringatan saat keuangan masuk status Waspada atau Darurat"
            }
            val reminderChannel = NotificationChannel(
                REMINDER_CHANNEL_ID,
                REMINDER_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Pengingat harian untuk mencatat pengeluaran hari ini"
            }
            manager.createNotificationChannel(statusChannel)
            manager.createNotificationChannel(reminderChannel)
        }
    }

    fun notifyIfStatusCritical(
        context: Context,
        status: FinancialStatus,
        dailyAllowance: Double,
        estimatedDays: Int
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastStatus = prefs.getString(KEY_LAST_STATUS, null)

        if (status == FinancialStatus.SULTAN) {
            prefs.edit().putString(KEY_LAST_STATUS, status.name).apply()
            return
        }

        if (lastStatus == status.name) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        createNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when (status) {
            FinancialStatus.WASPADA -> "Peringatan KosSaku: Status Waspada"
            FinancialStatus.DARURAT -> "Peringatan KosSaku: Status Darurat"
            FinancialStatus.SULTAN -> return
        }
        val message = "Jatah harian tersisa ${CurrencyFormatter.format(dailyAllowance)} " +
            "(cukup $estimatedDays hari lagi). Cek rekomendasi menu hemat."

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        prefs.edit().putString(KEY_LAST_STATUS, status.name).apply()
    }

    fun showDailyReminderNotification(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        createNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val message = "Sudah catat pengeluaran hari ini? Luangkan 10 detik agar sisa jatah harianmu tetap akurat."
        val notification = NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Pengingat Harian KosSaku")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(REMINDER_NOTIFICATION_ID, notification)
    }
}
