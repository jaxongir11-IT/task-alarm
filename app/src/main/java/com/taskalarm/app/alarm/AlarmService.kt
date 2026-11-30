package com.taskalarm.app.alarm

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.taskalarm.app.data.AppDatabase
import com.taskalarm.app.data.RepeatMode
import com.taskalarm.app.ui.screens.AlarmRingActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class AlarmService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: return START_NOT_STICKY

        when (action) {
            ACTION_START_ALARM -> {
                val taskId = intent.getLongExtra(AlarmReceiver.EXTRA_TASK_ID, -1L)
                val title = intent.getStringExtra(AlarmReceiver.EXTRA_TASK_TITLE) ?: "Vazifa eslatmasi"
                val desc = intent.getStringExtra(AlarmReceiver.EXTRA_TASK_DESC) ?: ""
                val vibrate = intent.getBooleanExtra(AlarmReceiver.EXTRA_VIBRATE, true)
                val ringtoneUri = intent.getStringExtra(AlarmReceiver.EXTRA_RINGTONE) ?: ""

                startForegroundAlarm(taskId, title, desc, vibrate, ringtoneUri)
            }
            ACTION_STOP_ALARM -> {
                stopAlarm()
            }
            ACTION_SNOOZE_ALARM -> {
                val taskId = intent.getLongExtra(AlarmReceiver.EXTRA_TASK_ID, -1L)
                handleSnooze(taskId)
            }
            ACTION_COMPLETE_ALARM -> {
                val taskId = intent.getLongExtra(AlarmReceiver.EXTRA_TASK_ID, -1L)
                handleComplete(taskId)
            }
        }

        return START_NOT_STICKY
    }

    private fun startForegroundAlarm(
        taskId: Long,
        title: String,
        desc: String,
        vibrate: Boolean,
        ringtoneUriString: String
    ) {
        val channelId = createNotificationChannel()

        // To'liq ekranli budilnik oynasi uchun Intent
        val fullScreenIntent = Intent(this, AlarmRingActivity::class.java).apply {
            putExtra(AlarmReceiver.EXTRA_TASK_ID, taskId)
            putExtra(AlarmReceiver.EXTRA_TASK_TITLE, title)
            putExtra(AlarmReceiver.EXTRA_TASK_DESC, desc)
            putExtra(AlarmReceiver.EXTRA_VIBRATE, vibrate)
            putExtra(AlarmReceiver.EXTRA_RINGTONE, ringtoneUriString)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION
        }

        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            taskId.toInt(),
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val completeIntent = Intent(this, AlarmService::class.java).apply {
            action = ACTION_COMPLETE_ALARM
            putExtra(AlarmReceiver.EXTRA_TASK_ID, taskId)
        }
        val completePendingIntent = PendingIntent.getService(
            this,
            (taskId * 10 + 1).toInt(),
            completeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(this, AlarmService::class.java).apply {
            action = ACTION_SNOOZE_ALARM
            putExtra(AlarmReceiver.EXTRA_TASK_ID, taskId)
        }
        val snoozePendingIntent = PendingIntent.getService(
            this,
            (taskId * 10 + 2).toInt(),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, AlarmService::class.java).apply {
            action = ACTION_STOP_ALARM
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            (taskId * 10 + 3).toInt(),
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bigTextStyle = NotificationCompat.BigTextStyle()
            .setBigContentTitle("⏰ $title")
            .bigText(if (desc.isNotBlank()) "$desc\n(Budilnik chalinmoqda...)" else "Vaqt keldi! Vazifani bajaring.")

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("⏰ $title")
            .setContentText(if (desc.isNotBlank()) desc else "Vaqt keldi! Vazifani bajaring.")
            .setStyle(bigTextStyle)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .addAction(android.R.drawable.checkbox_on_background, "✅ Bajarildi", completePendingIntent)
            .addAction(android.R.drawable.ic_popup_sync, "⏳ 5 daqiqa", snoozePendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "❌ O'chirish", stopPendingIntent)
            .build()

        startForeground(NOTIFICATION_ID, notification)

        // Telefon "Bezuk" (Ovozsiz / Vibratsiya / DND) rejimida bo'lsa ovozi chiqmasin!
        if (shouldPlaySound()) {
            playAlarmSound(ringtoneUriString)
        } else {
            Log.d("AlarmService", "Telefon ovozsiz (bezuk) rejimda — ovoz chalinmadi.")
        }

        if (shouldVibrate(vibrate)) {
            startVibration()
        }

        // 1. Activity'ni to'g'ridan-to'g'ri ochishga harakat qilish
        try {
            startActivity(fullScreenIntent)
        } catch (e: Exception) {
            Log.e("AlarmService", "Activity to'g'ridan-to'g'ri ochilmadi: ${e.message}")
        }

        // 2. Ekran ochiq paytda tizim Activity'ni bloklasa (Xiaomi/Samsung/Android 10+),
        //    350ms dan keyin tekshirib, System Overlay orqali butun ekranni egallagan katta oynani chiqarish
        mainHandler.postDelayed({
            if (!AlarmRingActivity.isCurrentlyVisible && canDrawOverlaysSafely()) {
                showFullScreenOverlay(taskId, title, desc)
            }
        }, 350)

        scheduleNextOccurrenceIfRepeating(taskId)
    }

    private fun shouldPlaySound(): Boolean {
        return try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val isNormalRinger = audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL
            val isDndOff = notificationManager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
            val hasRingVolume = audioManager.getStreamVolume(AudioManager.STREAM_RING) > 0

            isNormalRinger && isDndOff && hasRingVolume
        } catch (e: Exception) {
            true
        }
    }

    private fun shouldVibrate(taskWantsVibration: Boolean): Boolean {
        if (!taskWantsVibration) return false
        return try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val isSilent = audioManager.ringerMode == AudioManager.RINGER_MODE_SILENT
            val isDndActive = notificationManager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
            !isSilent && !isDndActive
        } catch (e: Exception) {
            true
        }
    }

    private fun canDrawOverlaysSafely(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(this)
        } else {
            true
        }
    }

    /**
     * Ekran ochiq paytda ham telefon ekranini to'liq qoplab chiqadigan katta budilnik oynasi (Overlay)
     */
    private fun showFullScreenOverlay(taskId: Long, title: String, desc: String) {
        if (overlayView != null) return
        try {
            val density = resources.displayMetrics.density
            fun dp(value: Int): Int = (value * density).toInt()

            val root = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(24), dp(56), dp(24), dp(36))
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(
                        Color.parseColor("#1E1B4B"),
                        Color.parseColor("#0F172A"),
                        Color.parseColor("#020617")
                    )
                )
            }

            // Vaqt
            val currentTime = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            val timeView = TextView(this).apply {
                text = "⏰ $currentTime"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 52f)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
            }
            root.addView(timeView)

            val labelView = TextView(this).apply {
                text = "VAZIFA VAQTI KELDI!"
                setTextColor(Color.parseColor("#F59E0B"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, dp(24))
            }
            root.addView(labelView)

            // O'rta karta: Vazifa nomi va izohi
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(28), dp(24), dp(28))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1E293B"))
                    cornerRadius = dp(24).toFloat()
                    setStroke(dp(1), Color.parseColor("#4F46E5"))
                }
            }
            val cardParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                weight = 1f
                bottomMargin = dp(24)
            }

            val titleView = TextView(this).apply {
                text = title
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
            }
            card.addView(titleView)

            if (desc.isNotBlank()) {
                val descView = TextView(this).apply {
                    text = desc
                    setTextColor(Color.parseColor("#CBD5E1"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(12), 0, 0)
                }
                card.addView(descView)
            }
            root.addView(card, cardParams)

            // Tugmalar paneli
            fun makeButton(textStr: String, bgColor: Int, strokeColor: Int? = null): Button {
                return Button(this).apply {
                    text = textStr
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setTypeface(null, Typeface.BOLD)
                    isAllCaps = false
                    background = GradientDrawable().apply {
                        setColor(bgColor)
                        cornerRadius = dp(16).toFloat()
                        if (strokeColor != null) setStroke(dp(1), strokeColor)
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(56)
                    ).apply {
                        bottomMargin = dp(12)
                    }
                }
            }

            // 1. Bajarildi
            val btnComplete = makeButton("✅  Bajarildi", Color.parseColor("#10B981"))
            btnComplete.setOnClickListener { handleComplete(taskId) }
            root.addView(btnComplete)

            // 2. Snooze (5 daqiqa)
            val btnSnooze = makeButton(
                "⏳  5 daqiqaga kechiktirish (Snooze)",
                Color.parseColor("#1E293B"),
                Color.parseColor("#F59E0B")
            )
            btnSnooze.setOnClickListener { handleSnooze(taskId) }
            root.addView(btnSnooze)

            // 3. O'chirish
            val btnDismiss = makeButton(
                "✖  Budilnikni o'chirish",
                Color.parseColor("#331E29"),
                Color.parseColor("#EF4444")
            ).apply {
                setTextColor(Color.parseColor("#FCA5A5"))
            }
            btnDismiss.setOnClickListener { stopAlarm() }
            root.addView(btnDismiss)

            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
                PixelFormat.TRANSLUCENT
            )

            windowManager?.addView(root, params)
            overlayView = root
        } catch (e: Exception) {
            Log.e("AlarmService", "Overlay ko'rsatishda xatolik: ${e.message}")
        }
    }

    private fun removeFullScreenOverlay() {
        mainHandler.post {
            overlayView?.let { view ->
                try {
                    windowManager?.removeView(view)
                } catch (e: Exception) {
                    Log.e("AlarmService", "Overlay o'chirishda xatolik: ${e.message}")
                }
                overlayView = null
            }
        }
    }

    private fun playAlarmSound(ringtoneUriString: String) {
        try {
            mediaPlayer?.release()
            val uri = if (ringtoneUriString.isNotBlank()) {
                Uri.parse(ringtoneUriString)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            }

            mediaPlayer = MediaPlayer().apply {
                setDataSource(applicationContext, uri)
                val audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setLegacyStreamType(AudioManager.STREAM_ALARM)
                    .build()
                setAudioAttributes(audioAttributes)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e("AlarmService", "Ovoz chalishda xatolik: ${e.message}")
        }
    }

    private fun startVibration() {
        val pattern = longArrayOf(0, 800, 400, 800, 400)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(pattern, 0)
        }
    }

    private fun stopAlarm() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
            mediaPlayer = null
        } catch (e: Exception) {
            Log.e("AlarmService", "MediaPlayer to'xtatish xatosi: ${e.message}")
        }
        vibrator?.cancel()
        removeFullScreenOverlay()
        AlarmRingActivity.closeIfOpen()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun scheduleNextOccurrenceIfRepeating(taskId: Long) {
        if (taskId == -1L) return
        serviceScope.launch {
            val db = AppDatabase.getInstance(applicationContext)
            val task = db.taskDao().getTaskById(taskId)
            if (task != null && task.isEnabled && !task.isCompleted && task.repeatMode != RepeatMode.ONCE) {
                val scheduler = AlarmScheduler(applicationContext)
                val nextTime = scheduler.calculateNextTriggerTime(task)
                if (nextTime > System.currentTimeMillis()) {
                    val updatedTask = task.copy(triggerTimeMillis = nextTime)
                    db.taskDao().updateTask(updatedTask)
                    scheduler.schedule(updatedTask)
                }
            }
        }
    }

    private fun handleComplete(taskId: Long) {
        serviceScope.launch {
            if (taskId != -1L) {
                val db = AppDatabase.getInstance(applicationContext)
                val task = db.taskDao().getTaskById(taskId)
                if (task != null) {
                    if (task.repeatMode == RepeatMode.ONCE) {
                        db.taskDao().updateTask(task.copy(isCompleted = true, isEnabled = false))
                    } else {
                        val scheduler = AlarmScheduler(applicationContext)
                        val nextTime = scheduler.calculateNextTriggerTime(task)
                        val updatedTask = task.copy(triggerTimeMillis = nextTime, isEnabled = true)
                        db.taskDao().updateTask(updatedTask)
                        scheduler.schedule(updatedTask)
                    }
                }
            }
        }
        stopAlarm()
    }

    private fun handleSnooze(taskId: Long) {
        serviceScope.launch {
            if (taskId != -1L) {
                val db = AppDatabase.getInstance(applicationContext)
                val task = db.taskDao().getTaskById(taskId)
                if (task != null) {
                    AlarmScheduler(applicationContext).scheduleSnooze(task, 5)
                }
            }
        }
        stopAlarm()
    }

    private fun createNotificationChannel(): String {
        val channelId = "TASK_ALARM_CHANNEL_V2"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Vazifalar Budilnigi Xabari"
            val descriptionText = "Budilnik jiringlaganda ko'rinadigan to'liq ekran xabari"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(channelId, name, importance).apply {
                description = descriptionText
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setBypassDnd(false) // Telefon "Bezovta qilinmasin" (DND) rejimida ovoz chiqarmaydi
            }
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
        return channelId
    }

    override fun onDestroy() {
        stopAlarm()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIFICATION_ID = 1001
        const val ACTION_START_ALARM = "ACTION_START_ALARM"
        const val ACTION_STOP_ALARM = "ACTION_STOP_ALARM"
        const val ACTION_SNOOZE_ALARM = "ACTION_SNOOZE_ALARM"
        const val ACTION_COMPLETE_ALARM = "ACTION_COMPLETE_ALARM"
    }
}
