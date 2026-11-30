package com.example.latent.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.example.latent.MainActivity
import com.example.latent.widget.EXTRA_LATENT_TAB

/** Plays completion chimes/vibrations and posts high-priority notifications for Timer & Pomodoro transitions. */
object TimerAlertManager {
    private const val CHANNEL_ID = "latent_timer_alerts_v2"
    private const val NOTIF_ID_TIMER = 4101
    private const val NOTIF_ID_POMODORO = 4102

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeRingtone: Ringtone? = null

    fun notifyTimerFinished(context: Context, goalMinutes: Int) {
        playCompletionSound(context)
        postAlertNotification(
            context = context,
            notificationId = NOTIF_ID_TIMER,
            title = "Focus timer finished",
            body = "Your ${goalMinutes}m focus timer is complete!",
        )
    }

    fun notifyPomodoroBreakStarting(
        context: Context,
        finishedRound: Int,
        breakMinutes: Int,
    ) {
        playCompletionSound(context)
        postAlertNotification(
            context = context,
            notificationId = NOTIF_ID_POMODORO,
            title = "Focus round $finishedRound finished!",
            body = "${breakMinutes}m break timer is starting now · Camera stopped recording",
        )
    }

    fun notifyPomodoroBreakFinished(
        context: Context,
        nextRound: Int,
        focusMinutes: Int,
        breakMinutes: Int,
    ) {
        playCompletionSound(context)
        postAlertNotification(
            context = context,
            notificationId = NOTIF_ID_POMODORO,
            title = "${breakMinutes}m break finished!",
            body = "Focus round $nextRound (${focusMinutes}m) is starting now",
        )
    }

    /** Plays the device notification sound (with ToneGenerator fallback) and a short haptic pulse. */
    fun playCompletionSound(context: Context) {
        val appCtx = context.applicationContext
        mainHandler.post {
            val playedRingtone = runCatching {
                activeRingtone?.stop()
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                val ringtone = RingtoneManager.getRingtone(appCtx, uri)
                if (ringtone != null) {
                    ringtone.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    ringtone.play()
                    activeRingtone = ringtone
                    true
                } else {
                    false
                }
            }.getOrDefault(false)

            if (!playedRingtone) {
                runCatching {
                    val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
                    tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 500)
                    mainHandler.postDelayed({ runCatching { tg.release() } }, 650L)
                }
            }

            triggerVibration(appCtx)
        }
    }

    private fun triggerVibration(context: Context) {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() != true) return@runCatching
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(280L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(280L)
            }
        }
    }

    private fun postAlertNotification(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
    ) {
        val appCtx = context.applicationContext
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Timer & Pomodoro Alerts",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Alerts when focus timers finish or Pomodoro breaks start and end."
                setSound(null, null) // Sound is played explicitly via playCompletionSound() to avoid double audio
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }

        val tapIntent = Intent(appCtx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_LATENT_TAB, 0)
        }
        val pi = PendingIntent.getActivity(
            appCtx,
            notificationId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notif = NotificationCompat.Builder(appCtx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        try {
            nm.notify(notificationId, notif)
        } catch (_: SecurityException) {
        }
    }
}
