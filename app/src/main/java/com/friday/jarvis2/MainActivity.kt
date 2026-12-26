package com.friday.jarvis2

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.friday.jarvis2.data.CallLogEntity
import com.friday.jarvis2.ui.ArcReactorOrb
import com.friday.jarvis2.ui.DashboardUiState
import com.friday.jarvis2.ui.JarvisColors
import com.friday.jarvis2.ui.JarvisTheme
import com.friday.jarvis2.ui.JarvisViewModel
import com.friday.jarvis2.ui.OrbState
import kotlinx.coroutines.delay

enum class AppStep { SPLASH, API_KEY, PERMISSIONS, HOME }
enum class HomeTab(val label: String) {
    CORE("Core"), CALLS("Call Logs"), PERMISSIONS("Permissions"), SETTINGS("Settings")
}

class MainActivity : ComponentActivity() {
    private val viewModel: JarvisViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            JarvisTheme {
                JarvisRootApp(viewModel)
            }
        }
    }
}

@Composable
private fun JarvisRootApp(viewModel: JarvisViewModel) {
    var step by remember { mutableStateOf(AppStep.SPLASH) }
    var currentTab by remember { mutableStateOf(HomeTab.CORE) }

    val uiState by viewModel.uiState.collectAsState()
    val callLogs by viewModel.callLogs.collectAsState()
    val coreRunning by viewModel.isCoreRunning.collectAsState()

    LaunchedEffect(Unit) {
        delay(2200L)
        step = if (viewModel.hasCompletedOnboarding()) AppStep.HOME else AppStep.API_KEY
    }

    when (step) {
        AppStep.SPLASH -> SplashScreen()
        AppStep.API_KEY -> ApiKeySetupScreen(
            initialKey = viewModel.getSavedApiKey(),
            selectedModel = uiState.selectedModel,
            availableModels = uiState.availableModels,
            verifying = uiState.verifyingKey,
            statusMessage = uiState.statusMessage,
            onSelectModel = viewModel::selectModel,
            onVerifyAndSave = { key, model ->
                viewModel.verifyAndSaveApiKey(key, model) {
                    step = AppStep.PERMISSIONS
                }
            }
        )
        AppStep.PERMISSIONS -> PermissionsWizardScreen(
            showContinueButton = true,
            onContinue = {
                viewModel.completeOnboarding()
                step = AppStep.HOME
            }
        )
        AppStep.HOME -> Scaffold(
            containerColor = JarvisColors.VoidBg,
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF07101F)) {
                    HomeTab.entries.forEach { tab ->
                        val icon = when (tab) {
                            HomeTab.CORE -> Icons.Default.Dashboard
                            HomeTab.CALLS -> Icons.Default.Call
                            HomeTab.PERMISSIONS -> Icons.Default.Security
                            HomeTab.SETTINGS -> Icons.Default.Settings
                        }
                        NavigationBarItem(
                            selected = currentTab == tab,
                            onClick = { currentTab = tab },
                            icon = { Icon(icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(JarvisColors.VoidBg)
                    .padding(padding)
            ) {
                when (currentTab) {
                    HomeTab.CORE -> DashboardScreen(
                        state = uiState,
                        coreRunning = coreRunning,
                        onToggleVoice = viewModel::toggleVoiceControl,
                        onToggleAutoAnswer = viewModel::toggleAutoAnswer,
                        onToggleWhatsapp = viewModel::toggleWhatsappReply,
                        onSendCommand = viewModel::sendCommand,
                        onConfirmPending = viewModel::confirmPendingAction,
                        onCancelPending = viewModel::cancelPendingAction,
                        onGoodFeedback = viewModel::recordGoodFeedback,
                        onTeachRule = viewModel::teachCorrectionRule,
                        onStartCore = viewModel::startCoreService
                    )
                    HomeTab.CALLS -> CallLogsScreen(callLogs, onClearAll = viewModel::clearCallLogs)
                    HomeTab.PERMISSIONS -> PermissionsWizardScreen(showContinueButton = false, onContinue = {})
                    HomeTab.SETTINGS -> SettingsScreen(
                        state = uiState,
                        initialKey = viewModel.getSavedApiKey(),
                        onUpdateDelay = viewModel::updateDelaySeconds,
                        onSelectModel = viewModel::selectModel,
                        onRefreshModels = { viewModel.refreshModels() },
                        onVerifyKey = { key -> viewModel.verifyAndSaveApiKey(key, uiState.selectedModel) {} },
                        onToggleVoiceLock = viewModel::toggleOwnerVoiceLock,
                        onUpdateVoiceThreshold = viewModel::updateOwnerVoiceThreshold,
                        onEnrollVoice = viewModel::enrollOwnerVoiceSample,
                        onTestVoice = viewModel::testOwnerVoice,
                        onResetVoice = viewModel::resetOwnerVoiceprint
                    )
                }
            }
        }
    }
}

@Composable
private fun SplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF0C2A47), Color(0xFF060E1D), JarvisColors.VoidBg),
                    radius = 900f
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ArcReactorOrb(state = OrbState.THINKING, size = 220.dp)
            Spacer(modifier = Modifier.height(30.dp))
            Text(
                text = "VEDA",
                color = Color(0xFFE0F7FF),
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 10.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Your 24/7 Personal AI Assistant",
                color = JarvisColors.IceBlue.copy(alpha = 0.85f),
                fontSize = 14.sp,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(28.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .width(180.dp)
                    .height(4.dp)
                    .clip(CircleShape),
                color = JarvisColors.ArcCyan,
                trackColor = Color(0xFF10233D)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Initializing voice core...",
                color = JarvisColors.TextMuted,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun ApiKeySetupScreen(
    initialKey: String,
    selectedModel: String,
    availableModels: List<String>,
    verifying: Boolean,
    statusMessage: String,
    onSelectModel: (String) -> Unit,
    onVerifyAndSave: (String, String) -> Unit
) {
    var apiKey by remember { mutableStateOf(initialKey) }
    var modelDraft by remember(selectedModel) { mutableStateOf(selectedModel) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(JarvisColors.VoidBg)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Step 1: Gemini API Key", color = JarvisColors.ArcCyan, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            "Enter your Google Gemini API key. Supports all Gemini 2.5+ models with automatic fallback.",
            color = JarvisColors.TextMuted,
            fontSize = 14.sp
        )
        Spacer(modifier = Modifier.height(20.dp))
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("Gemini API Key") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text("Preferred Model (auto-falls back if unavailable)", color = JarvisColors.TextPrimary, fontSize = 12.sp)
        Spacer(modifier = Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(availableModels) { model ->
                FilterChip(
                    selected = modelDraft == model,
                    onClick = {
                        modelDraft = model
                        onSelectModel(model)
                    },
                    label = { Text(model, fontSize = 11.sp) }
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = modelDraft,
            onValueChange = { modelDraft = it },
            label = { Text("Or enter custom model ID (e.g. gemini-3.5-flash-lite)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(statusMessage, color = JarvisColors.IceBlue, fontSize = 12.sp)
        Spacer(modifier = Modifier.height(18.dp))
        Button(
            onClick = { onVerifyAndSave(apiKey, modelDraft) },
            enabled = !verifying && apiKey.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = JarvisColors.ArcCyan),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Text(if (verifying) "Verifying..." else "Verify & Save Key", color = Color(0xFF020617), fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PermissionsWizardScreen(
    showContinueButton: Boolean,
    onContinue: () -> Unit
) {
    val context = LocalContext.current
    var refreshTick by remember { mutableStateOf(0) }

    val runtimeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshTick++ }

    fun isGranted(perm: String): Boolean =
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

    val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val batteryExempt = powerManager.isIgnoringBatteryOptimizations(context.packageName)
    val overlayGranted = Settings.canDrawOverlays(context)
    val writeSettingsGranted = Settings.System.canWrite(context)

    val items = remember(refreshTick, batteryExempt, overlayGranted, writeSettingsGranted) {
        listOf(
            Triple("Microphone", isGranted(Manifest.permission.RECORD_AUDIO)) {
                runtimeLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            },
            Triple("Phone & Call Control", isGranted(Manifest.permission.ANSWER_PHONE_CALLS) && isGranted(Manifest.permission.READ_PHONE_STATE)) {
                runtimeLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_PHONE_STATE,
                        Manifest.permission.ANSWER_PHONE_CALLS,
                        Manifest.permission.READ_CALL_LOG,
                        Manifest.permission.CALL_PHONE
                    )
                )
            },
            Triple("Contacts & SMS", isGranted(Manifest.permission.READ_CONTACTS) && isGranted(Manifest.permission.SEND_SMS)) {
                runtimeLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_CONTACTS,
                        Manifest.permission.SEND_SMS,
                        Manifest.permission.READ_SMS
                    )
                )
            },
            Triple("Overlay Display", overlayGranted) {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                )
            },
            Triple("Accessibility Service", false) {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            Triple("Notification Listener", false) {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            },
            Triple("Modify System Settings", writeSettingsGranted) {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                )
            },
            Triple("Battery Optimization Exemption", batteryExempt) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                    )
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(JarvisColors.VoidBg)
            .padding(20.dp)
    ) {
        Text("All Permissions Wizard", color = JarvisColors.ArcCyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Text("Grant permissions so Jarvis 2.0 can answer calls, run 24/7, and reply on WhatsApp.", color = JarvisColors.TextMuted, fontSize = 13.sp)
        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items) { (label, granted, action) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(JarvisColors.GlassSurface, RoundedCornerShape(14.dp))
                        .border(1.dp, JarvisColors.CyanBorder, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(label, color = JarvisColors.TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    if (granted) {
                        Icon(Icons.Default.CheckCircle, contentDescription = "Granted", tint = JarvisColors.EmeraldOk)
                    } else {
                        TextButton(onClick = action) {
                            Text("Grant", color = JarvisColors.ArcCyan)
                        }
                    }
                }
            }
        }

        if (showContinueButton) {
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onContinue,
                colors = ButtonDefaults.buttonColors(containerColor = JarvisColors.ArcCyan),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text("Launch Jarvis 2.0 Dashboard", color = Color(0xFF020617), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun DashboardScreen(
    state: DashboardUiState,
    coreRunning: Boolean,
    onToggleVoice: (Boolean) -> Unit,
    onToggleAutoAnswer: (Boolean) -> Unit,
    onToggleWhatsapp: (Boolean) -> Unit,
    onSendCommand: (String) -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onGoodFeedback: () -> Unit,
    onTeachRule: (String) -> Unit,
    onStartCore: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var showTeachBox by remember { mutableStateOf(false) }
    var teachText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF071528), JarvisColors.VoidBg)
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(JarvisColors.GlassSurface, RoundedCornerShape(16.dp))
                .border(1.dp, JarvisColors.CyanBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "VEDA",
                    color = Color(0xFFE0F7FF),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 4.sp
                )
                Text(
                    text = state.selectedModel,
                    color = JarvisColors.TextMuted,
                    fontSize = 11.sp
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(
                        if (coreRunning) Color(0xFF063A2B) else Color(0xFF2B210B),
                        CircleShape
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (coreRunning) JarvisColors.EmeraldOk else JarvisColors.AmberWarn)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (coreRunning) "24/7 ACTIVE" else "STANDBY",
                    color = if (coreRunning) JarvisColors.EmeraldOk else JarvisColors.AmberWarn,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Hero Arc Reactor Card + Speech Output
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF0B2540), Color(0xFF071324)),
                        radius = 480f
                    ),
                    RoundedCornerShape(22.dp)
                )
                .border(1.dp, JarvisColors.CyanBorder, RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ArcReactorOrb(state = state.orbState, size = 178.dp)
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF050E1C), RoundedCornerShape(14.dp))
                    .border(1.dp, Color(0x2838BDF8), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = state.lastAssistantReply,
                    color = JarvisColors.IceBlue,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Say 'Veda' anytime for instant response",
                color = JarvisColors.TextMuted,
                fontSize = 11.sp
            )
        }

        if (state.pendingAction != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1F1607), RoundedCornerShape(16.dp))
                    .border(1.dp, JarvisColors.AmberWarn, RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Text(
                    text = "CONFIRMATION REQUIRED",
                    color = JarvisColors.AmberWarn,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(state.pendingAction.promptText, color = JarvisColors.TextPrimary, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onConfirmPending,
                        colors = ButtonDefaults.buttonColors(containerColor = JarvisColors.ArcCyan)
                    ) {
                        Text("Confirm", color = Color(0xFF020617), fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(onClick = onCancelPending) {
                        Text("Cancel", color = JarvisColors.AmberWarn)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Self-Learning & 24/7 Action Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onGoodFeedback,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    if (state.accuracyPercent != null) "Good ${state.accuracyPercent}%" else "Good",
                    color = JarvisColors.EmeraldOk,
                    fontSize = 11.sp
                )
            }
            OutlinedButton(
                onClick = { showTeachBox = !showTeachBox },
                modifier = Modifier.weight(1f)
            ) {
                Text("Teach (${state.learnedRulesCount})", color = JarvisColors.ArcCyan, fontSize = 11.sp)
            }
            if (!coreRunning) {
                Button(
                    onClick = onStartCore,
                    colors = ButtonDefaults.buttonColors(containerColor = JarvisColors.ArcCyan),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Start 24/7", color = Color(0xFF020617), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (showTeachBox) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(JarvisColors.GlassSurface, RoundedCornerShape(14.dp))
                    .border(1.dp, JarvisColors.CyanBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                OutlinedTextField(
                    value = teachText,
                    onValueChange = { teachText = it },
                    placeholder = { Text("Galti batayein, Veda yaad rakhegi...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        onTeachRule(teachText)
                        teachText = ""
                        showTeachBox = false
                    }
                ) {
                    Text("Save", color = JarvisColors.ArcCyan)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusBox("Gemini", if (state.geminiConnected) "Online" else "Offline", Modifier.weight(1f))
            StatusBox("Core", if (coreRunning) "Active" else "Standby", Modifier.weight(1f))
            StatusBox("Auto-Call", if (state.autoAnswerCalls) "ON" else "OFF", Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(12.dp))
        ToggleRow("Voice Control ('Veda')", state.voiceControl, onToggleVoice)
        Spacer(modifier = Modifier.height(8.dp))
        ToggleRow("Auto-Answer Calls", state.autoAnswerCalls, onToggleAutoAnswer)
        Spacer(modifier = Modifier.height(8.dp))
        ToggleRow("WhatsApp Smart Reply", state.whatsappReply, onToggleWhatsapp)

        Spacer(modifier = Modifier.height(14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(JarvisColors.GlassSurface, RoundedCornerShape(18.dp))
                .border(1.dp, JarvisColors.CyanBorder, RoundedCornerShape(18.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Say 'Veda' or type command...") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(
                onClick = {
                    onSendCommand(inputText)
                    inputText = ""
                },
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(JarvisColors.ArcCyan)
            ) {
                Icon(Icons.Default.Send, contentDescription = "Send", tint = Color(0xFF020617))
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun StatusBox(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(JarvisColors.GlassSurface, RoundedCornerShape(12.dp))
            .border(1.dp, JarvisColors.CyanBorder, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Text(label, color = JarvisColors.TextMuted, fontSize = 11.sp)
        Text(value, color = JarvisColors.ArcCyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(JarvisColors.GlassSurface, RoundedCornerShape(12.dp))
            .border(1.dp, JarvisColors.CyanBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = JarvisColors.TextPrimary, fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CallLogsScreen(logs: List<CallLogEntity>, onClearAll: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("AI Call Logs", color = JarvisColors.ArcCyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (logs.isNotEmpty()) {
                TextButton(onClick = onClearAll) { Text("Clear", color = JarvisColors.AmberWarn) }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (logs.isEmpty()) {
            Text("No auto-answered calls logged yet.", color = JarvisColors.TextMuted, fontSize = 14.sp)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(logs) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(JarvisColors.GlassSurface, RoundedCornerShape(14.dp))
                            .border(1.dp, JarvisColors.CyanBorder, RoundedCornerShape(14.dp))
                            .padding(14.dp)
                    ) {
                        Text("${item.callerName} · ${item.durationSeconds}s · ${item.urgency}", color = JarvisColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(item.summary, color = JarvisColors.TextMuted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    state: DashboardUiState,
    initialKey: String,
    onUpdateDelay: (Int) -> Unit,
    onSelectModel: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onVerifyKey: (String) -> Unit,
    onToggleVoiceLock: (Boolean) -> Unit,
    onUpdateVoiceThreshold: (Int) -> Unit,
    onEnrollVoice: () -> Unit,
    onTestVoice: () -> Unit,
    onResetVoice: () -> Unit
) {
    var keyDraft by remember { mutableStateOf(initialKey) }
    var customModelDraft by remember(state.selectedModel) { mutableStateOf(state.selectedModel) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Settings", color = JarvisColors.ArcCyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(JarvisColors.GlassSurface, RoundedCornerShape(14.dp))
                .border(1.dp, JarvisColors.CyanBorder, RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Text("Gemini Model (2.5+ & All Available)", color = JarvisColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Text("Active: ${state.selectedModel}", color = JarvisColors.IceBlue, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.availableModels) { model ->
                    FilterChip(
                        selected = state.selectedModel == model,
                        onClick = { onSelectModel(model) },
                        label = { Text(model, fontSize = 11.sp) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = customModelDraft,
                onValueChange = { customModelDraft = it },
                label = { Text("Custom Gemini Model ID") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onSelectModel(customModelDraft) },
                    colors = ButtonDefaults.buttonColors(containerColor = JarvisColors.ArcCyan)
                ) {
                    Text("Use Model", color = Color(0xFF020617))
                }
                OutlinedButton(
                    onClick = onRefreshModels,
                    enabled = !state.loadingModels
                ) {
                    Text(if (state.loadingModels) "Loading..." else "Fetch Live Models", color = JarvisColors.ArcCyan)
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(JarvisColors.GlassSurface, RoundedCornerShape(14.dp))
                .border(1.dp, JarvisColors.CyanBorder, RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Owner Voice Lock (Awaaz Pehchan)", color = JarvisColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Pehle aapki awaaz confirm karegi; baahar ki awaaz ignore karegi.", color = JarvisColors.IceBlue, fontSize = 11.sp)
                }
                Switch(checked = state.ownerVoiceLockEnabled, onCheckedChange = onToggleVoiceLock)
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text("Match Strictness: ${state.ownerVoiceThreshold}%", color = JarvisColors.TextPrimary, fontSize = 12.sp)
            Slider(
                value = state.ownerVoiceThreshold.toFloat(),
                onValueChange = { onUpdateVoiceThreshold(it.toInt()) },
                valueRange = 55f..90f
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onEnrollVoice,
                    enabled = !state.ownerVoiceBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = JarvisColors.ArcCyan)
                ) {
                    Text(
                        if (state.ownerVoiceEnrolled) "Re-Enroll (${state.ownerEnrollProgress}/3)"
                        else "Enroll Voice (${state.ownerEnrollProgress}/3)",
                        color = Color(0xFF020617),
                        fontSize = 12.sp
                    )
                }
                if (state.ownerVoiceEnrolled) {
                    OutlinedButton(onClick = onTestVoice, enabled = !state.ownerVoiceBusy) {
                        Text("Test", color = JarvisColors.ArcCyan, fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = onResetVoice, enabled = !state.ownerVoiceBusy) {
                        Text("Reset", color = JarvisColors.AmberWarn, fontSize = 12.sp)
                    }
                }
            }
            if (state.ownerVoiceStatus.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(state.ownerVoiceStatus, color = JarvisColors.IceBlue, fontSize = 12.sp)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(JarvisColors.GlassSurface, RoundedCornerShape(14.dp))
                .border(1.dp, JarvisColors.CyanBorder, RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Text("Auto-Answer Delay: ${state.autoAnswerDelaySec} seconds", color = JarvisColors.TextPrimary, fontSize = 14.sp)
            Slider(
                value = state.autoAnswerDelaySec.toFloat(),
                onValueChange = { onUpdateDelay(it.toInt()) },
                valueRange = 1f..20f
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(JarvisColors.GlassSurface, RoundedCornerShape(14.dp))
                .border(1.dp, JarvisColors.CyanBorder, RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Text("Update Gemini API Key", color = JarvisColors.TextPrimary, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = { onVerifyKey(keyDraft) },
                colors = ButtonDefaults.buttonColors(containerColor = JarvisColors.ArcCyan)
            ) {
                Text("Verify & Update Key", color = Color(0xFF020617))
            }
            if (state.statusMessage.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(state.statusMessage, color = JarvisColors.IceBlue, fontSize = 12.sp)
            }
        }
    }
}
