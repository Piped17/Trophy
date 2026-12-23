package dev.trophy.app.timer

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.trophy.app.R
import dev.trophy.app.TrophyApplication

/** Schedules the end of rest with AlarmManager and shows a countdown notification while resting. */
class AndroidRestAlarm(context: Context) : RestAlarm {
    private val context = context.applicationContext
    private val alarms = this.context.getSystemService(AlarmManager::class.java)

    override fun schedule(endsAt: Long) {
        val intent = RestNotifications.finishedIntent(context, endsAt)
        // Exact so the buzz lands on time; without the exact-alarm permission Android may delay it a little.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAt, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAt, intent)
        }
        RestNotifications.showCountdown(context, endsAt)
    }

    override fun cancel() {
        alarms.cancel(RestNotifications.finishedIntent(context))
        RestNotifications.cancelCountdown(context)
    }
}

/** Fires when rest is over: clears the timer and alerts with a notification and vibration. */
class RestFinishedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val endsAt = intent.getLongExtra(RestNotifications.EXTRA_ENDS_AT, 0L)
        val timer = (context.applicationContext as TrophyApplication).container.restTimer
        timer.finished(endsAt)
        // A newer rest keeps its own countdown notification.
        if (timer.state.value == null) RestNotifications.cancelCountdown(context)
        // The "rest over" channel vibrates; without notification access, vibrate directly instead.
        if (!RestNotifications.showDone(context)) RestNotifications.vibrate(context)
    }
}

object RestNotifications {
    const val EXTRA_ENDS_AT = "ends_at"
    private const val TAG = "RestTimer"
    private const val CHANNEL_COUNTDOWN = "rest_countdown"
    private const val CHANNEL_DONE = "rest_done"
    private const val ID_COUNTDOWN = 1001
    private const val ID_DONE = 1002
    private val VIBRATION = longArrayOf(0, 400, 200, 400)

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_COUNTDOWN, "Rest countdown", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows the time left while you rest between sets"
                setShowBadge(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_DONE, "Rest over", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Tells you when it's time for your next set"
                enableVibration(true)
                vibrationPattern = VIBRATION
            },
        )
    }

    /** One request code for every rest, so scheduling a new one replaces the old alarm and cancel() matches it. */
    fun finishedIntent(context: Context, endsAt: Long = 0L): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, RestFinishedReceiver::class.java).putExtra(EXTRA_ENDS_AT, endsAt),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun showCountdown(context: Context, endsAt: Long) {
        val notification = NotificationCompat.Builder(context, CHANNEL_COUNTDOWN)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle("Resting")
            .setContentText("Next set when the timer runs out")
            .setWhen(endsAt)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openApp(context))
            .build()
        post(context, ID_COUNTDOWN, notification)
    }

    fun cancelCountdown(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_COUNTDOWN)
    }

    /** Returns false if the notification could not be shown (no permission or notifications off). */
    fun showDone(context: Context): Boolean {
        val notification = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle("Rest over")
            .setContentText("Time for your next set")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        if (!channelEnabled(context, CHANNEL_DONE)) return false
        return post(context, ID_DONE, notification)
    }

    private fun channelEnabled(context: Context, id: String): Boolean {
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(id)
        return channel != null && channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun vibrate(context: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        vibrator.vibrate(VibrationEffect.createWaveform(VIBRATION, -1))
    }

    private fun canNotify(context: Context): Boolean {
        val permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return permitted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    @SuppressLint("MissingPermission") // canNotify() checks POST_NOTIFICATIONS first.
    private fun post(context: Context, id: Int, notification: android.app.Notification): Boolean {
        if (!canNotify(context)) return false
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission was revoked", e)
            false
        }
    }

    private fun openApp(context: Context): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE)
    }
}
