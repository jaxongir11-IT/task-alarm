package com.taskalarm.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.taskalarm.app.BuildConfig
import com.taskalarm.app.data.RepeatMode
import com.taskalarm.app.data.Task
import com.taskalarm.app.ui.screens.AddEditTaskDialog
import com.taskalarm.app.ui.screens.MainScreen
import com.taskalarm.app.ui.screens.PermissionsDialog
import com.taskalarm.app.ui.theme.TaskAlarmTheme
import com.taskalarm.app.ui.viewmodel.TaskViewModel
import com.taskalarm.app.update.AppUpdater
import com.taskalarm.app.update.UpdateInfo
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: TaskViewModel by viewModels()

    private var selectedRingtoneUri by mutableStateOf<Uri?>(null)
    private var selectedRingtoneTitle by mutableStateOf("Standart Budilnik")

    // Ringtone tanlash intent natijasi
    private val ringtonePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            selectedRingtoneUri = uri
            if (uri != null) {
                val ringtone = RingtoneManager.getRingtone(this, uri)
                selectedRingtoneTitle = ringtone.getTitle(this) ?: "Tanlangan Ovoz"
            } else {
                selectedRingtoneTitle = "Ovozsiz"
            }
        }
    }

    // Android 13+ Notification ruxsat so'rovi
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    // Zaxira nusxa (Export JSON)
    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val json = viewModel.exportBackupJson()
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "✅ Zaxira nusxa muvaffaqiyatli saqlandi!", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Saqlashda xatolik: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // Zaxiradan tiklash (Import JSON)
    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val json = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                if (!json.isNullOrBlank()) {
                    viewModel.importBackupJson(json) { count ->
                        runOnUiThread {
                            if (count >= 0) {
                                Toast.makeText(this, "✅ $count ta vazifa tiklandi!", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(this, "Noto'g'ri zaxira fayli!", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(this, "Tiklashda xatolik: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("task_alarm_prefs", Context.MODE_PRIVATE)
        val isFirstRun = prefs.getBoolean("is_first_run", true)
        val askedOverlayV4 = prefs.getBoolean("asked_overlay_v4", false)
        val needsOverlay = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)
        val shouldShowPermsOnStart = isFirstRun || (!askedOverlayV4 && needsOverlay)

        setContent {
            TaskAlarmTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val scope = rememberCoroutineScope()
                    var showPermissionsDialog by remember { mutableStateOf(shouldShowPermsOnStart) }
                    var showAddEditDialog by remember { mutableStateOf(false) }
                    var taskToEdit by remember { mutableStateOf<Task?>(null) }
                    var defaultRepeatMode by remember { mutableStateOf(RepeatMode.ONCE) }

                    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
                    var isDownloadingUpdate by remember { mutableStateOf(false) }
                    var downloadProgress by remember { mutableIntStateOf(0) }

                    // Ilova ochilganda fonda avtomatik yangilanishni tekshirish
                    LaunchedEffect(Unit) {
                        val info = AppUpdater.checkForUpdate()
                        if (info != null) {
                            availableUpdate = info
                        }
                    }

                    MainScreen(
                        viewModel = viewModel,
                        onAddTaskClick = { tabIndex ->
                            taskToEdit = null
                            defaultRepeatMode = when (tabIndex) {
                                1 -> RepeatMode.DAILY
                                2 -> RepeatMode.CUSTOM_DAYS
                                else -> RepeatMode.ONCE
                            }
                            selectedRingtoneUri = null
                            selectedRingtoneTitle = "Standart Budilnik Ovozi"
                            showAddEditDialog = true
                        },
                        onEditTaskClick = { task ->
                            taskToEdit = task
                            if (task.ringtoneUri.isNotBlank()) {
                                try {
                                    val uri = Uri.parse(task.ringtoneUri)
                                    selectedRingtoneUri = uri
                                    val ringtone = RingtoneManager.getRingtone(this@MainActivity, uri)
                                    selectedRingtoneTitle = ringtone.getTitle(this@MainActivity) ?: "Tanlangan Ovoz"
                                } catch (_: Exception) {
                                    selectedRingtoneTitle = "Standart Budilnik Ovozi"
                                }
                            } else {
                                selectedRingtoneTitle = "Standart Budilnik Ovozi"
                            }
                            showAddEditDialog = true
                        },
                        onOpenPermissions = {
                            showPermissionsDialog = true
                        },
                        onExportBackup = {
                            exportBackupLauncher.launch("Vazifalar_Zaxira.json")
                        },
                        onImportBackup = {
                            importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                        },
                        onCheckUpdate = {
                            Toast.makeText(this@MainActivity, "Yangilanish tekshirilmoqda...", Toast.LENGTH_SHORT).show()
                            scope.launch {
                                val info = AppUpdater.checkForUpdate()
                                if (info != null) {
                                    availableUpdate = info
                                } else {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Sizda eng so'nggi versiya (v${BuildConfig.VERSION_NAME}) o'rnatilgan!",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    )

                    // Yangi versiya (Auto-Update) dialogi
                    availableUpdate?.let { update ->
                        AlertDialog(
                            onDismissRequest = {
                                if (!isDownloadingUpdate) availableUpdate = null
                            },
                            shape = RoundedCornerShape(24.dp),
                            title = {
                                Text(
                                    text = "Yangi versiya chiqdi (${update.versionTag})!",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = "Ilovaning yangi versiyasini yuklab olib, barcha vazifalaringiz saqlangan holda ustiga yangilashingiz mumkin.",
                                        fontSize = 14.sp
                                    )
                                    if (isDownloadingUpdate) {
                                        LinearProgressIndicator(
                                            progress = downloadProgress / 100f,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Text(
                                            text = "Yuklanmoqda: $downloadProgress%",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            },
                            confirmButton = {
                                Button(
                                    enabled = !isDownloadingUpdate,
                                    onClick = {
                                        isDownloadingUpdate = true
                                        downloadProgress = 0
                                        scope.launch {
                                            val file = AppUpdater.downloadApk(
                                                this@MainActivity,
                                                update.downloadUrl
                                            ) { pct -> downloadProgress = pct }
                                            isDownloadingUpdate = false
                                            if (file != null) {
                                                val started = AppUpdater.installApk(this@MainActivity, file)
                                                if (!started) {
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        "O'rnatish ruxsatini yoqing va qayta bosing",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                } else {
                                                    availableUpdate = null
                                                }
                                            } else {
                                                Toast.makeText(
                                                    this@MainActivity,
                                                    "Yuklab olishda xatolik (internetni tekshiring)",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    }
                                ) {
                                    Text(if (isDownloadingUpdate) "Yuklanmoqda..." else "Yangilash")
                                }
                            },
                            dismissButton = {
                                if (!isDownloadingUpdate) {
                                    TextButton(onClick = { availableUpdate = null }) {
                                        Text("Keyinroq")
                                    }
                                }
                            }
                        )
                    }

                    // Ruxsatlar oynasi
                    if (showPermissionsDialog) {
                        PermissionsDialog(
                            onDismiss = {
                                showPermissionsDialog = false
                                prefs.edit()
                                    .putBoolean("is_first_run", false)
                                    .putBoolean("asked_overlay_v4", true)
                                    .apply()
                            },
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                        )
                    }

                    // Vazifa qo'shish / tahrirlash dialogi
                    if (showAddEditDialog) {
                        AddEditTaskDialog(
                            taskToEdit = taskToEdit,
                            defaultRepeatMode = defaultRepeatMode,
                            onDismiss = { showAddEditDialog = false },
                            onSave = { task ->
                                val finalTask = if (selectedRingtoneUri != null) {
                                    task.copy(ringtoneUri = selectedRingtoneUri.toString())
                                } else {
                                    task
                                }
                                viewModel.saveTask(finalTask)
                                showAddEditDialog = false
                            },
                            onSelectRingtone = {
                                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Budilnik ovozini tanlang")
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, selectedRingtoneUri)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                }
                                ringtonePickerLauncher.launch(intent)
                            },
                            selectedRingtoneTitle = selectedRingtoneTitle
                        )
                    }
                }
            }
        }
    }
}
