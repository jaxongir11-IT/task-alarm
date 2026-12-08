package com.taskalarm.app.ui.screens

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.taskalarm.app.alarm.AlarmReceiver
import com.taskalarm.app.alarm.AlarmService
import com.taskalarm.app.ui.theme.*
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.*

class AlarmRingActivity : ComponentActivity() {

    private var currentTaskId by mutableLongStateOf(-1L)
    private var currentTitle by mutableStateOf("Vazifa Vaqti Bo'ldi!")
    private var currentDesc by mutableStateOf("")
    private var isMuted by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeInstance = WeakReference(this)

        // Ekran qulflangan hamda ochiq holatda ham yorug' va to'liq ko'rsatish
        unlockAndTurnScreenOn()
        readIntentExtras(intent)
        applyMutedState(AlarmService.isAudioMuted)

        setContent {
            TaskAlarmTheme {
                AlarmRingScreen(
                    title = currentTitle,
                    description = currentDesc,
                    isMuted = isMuted,
                    onComplete = {
                        val serviceIntent = Intent(this, AlarmService::class.java).apply {
                            action = AlarmService.ACTION_COMPLETE_ALARM
                            putExtra(AlarmReceiver.EXTRA_TASK_ID, currentTaskId)
                        }
                        startService(serviceIntent)
                        finishAndRemoveTask()
                    },
                    onSnooze = {
                        val serviceIntent = Intent(this, AlarmService::class.java).apply {
                            action = AlarmService.ACTION_SNOOZE_ALARM
                            putExtra(AlarmReceiver.EXTRA_TASK_ID, currentTaskId)
                        }
                        startService(serviceIntent)
                        finishAndRemoveTask()
                    },
                    onDismiss = {
                        val serviceIntent = Intent(this, AlarmService::class.java).apply {
                            action = AlarmService.ACTION_STOP_ALARM
                        }
                        startService(serviceIntent)
                        finishAndRemoveTask()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntentExtras(intent)
        if (!AlarmService.isAudioMuted) {
            unlockAndTurnScreenOn()
        }
        applyMutedState(AlarmService.isAudioMuted)
    }

    override fun onResume() {
        super.onResume()
        isCurrentlyVisible = true
        applyMutedState(AlarmService.isAudioMuted)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                triggerMuteFromVolumeKey()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun triggerMuteFromVolumeKey() {
        applyMutedState(true)
        val muteIntent = Intent(this, AlarmService::class.java).apply {
            action = AlarmService.ACTION_MUTE_ALARM
        }
        startService(muteIntent)
    }

    private fun applyMutedState(muted: Boolean) {
        isMuted = muted
        if (muted) {
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setTurnScreenOn(false)
            }
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setTurnScreenOn(true)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        isCurrentlyVisible = false
    }

    override fun onDestroy() {
        isCurrentlyVisible = false
        if (activeInstance?.get() == this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    private fun readIntentExtras(intent: Intent?) {
        currentTaskId = intent?.getLongExtra(AlarmReceiver.EXTRA_TASK_ID, -1L) ?: -1L
        currentTitle = intent?.getStringExtra(AlarmReceiver.EXTRA_TASK_TITLE) ?: "Vazifa Vaqti Bo'ldi!"
        currentDesc = intent?.getStringExtra(AlarmReceiver.EXTRA_TASK_DESC) ?: ""
    }

    private fun unlockAndTurnScreenOn() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            keyguardManager.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }

    companion object {
        @Volatile
        var isCurrentlyVisible: Boolean = false
        var activeInstance: WeakReference<AlarmRingActivity>? = null

        fun syncMutedState(muted: Boolean) {
            activeInstance?.get()?.let { activity ->
                activity.runOnUiThread {
                    try {
                        activity.applyMutedState(muted)
                    } catch (_: Exception) {}
                }
            }
        }

        fun closeIfOpen() {
            activeInstance?.get()?.runOnUiThread {
                try {
                    activeInstance?.get()?.finishAndRemoveTask()
                } catch (_: Exception) {}
            }
        }
    }
}

@Composable
fun AlarmRingScreen(
    title: String,
    description: String,
    isMuted: Boolean,
    onComplete: () -> Unit,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit
) {
    val currentTime = remember {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val rawPulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )
    val pulseScale = if (isMuted) 1f else rawPulseScale

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF1E1B4B),
                        Color(0xFF0F172A),
                        Color(0xFF020617)
                    )
                )
            )
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 48.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Yuqori qism: Vaqt va Budilnik belgisi
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .scale(pulseScale)
                        .background(
                            if (isMuted) AccentOrange.copy(alpha = 0.2f) else PrimaryIndigo.copy(alpha = 0.28f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.Default.VolumeOff else Icons.Default.Alarm,
                        contentDescription = "Budilnik",
                        tint = if (isMuted) AccentOrange else Color.White,
                        modifier = Modifier.size(64.dp)
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text = currentTime,
                    fontSize = 68.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    letterSpacing = 2.sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isMuted) AccentOrange.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f)
                ) {
                    Text(
                        text = if (isMuted) "🔇 Ovozi o'chirildi" else "🔇 Ovoz past (-) yoki Quvvat tugmasi — ovozni o'chirish",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isMuted) AccentOrange else Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // O'rta qism: Vazifa nomi va Izohi yirik harflarda
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color.White.copy(alpha = 0.08f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = title,
                        fontSize = 28.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    if (description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = description,
                            fontSize = 17.sp,
                            lineHeight = 24.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Pastki qism: 3 ta katta boshqaruv tugmasi
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Button(
                    onClick = onComplete,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SuccessGreen
                    )
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Bajarildi",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                OutlinedButton(
                    onClick = onSnooze,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Default.Snooze, contentDescription = null, tint = AccentOrange)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "5 daqiqaga kechiktirish (Snooze)",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, tint = DangerRed)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Budilnikni o'chirish",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DangerRed
                    )
                }
            }
        }
    }
}
