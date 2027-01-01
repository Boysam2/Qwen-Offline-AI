package dev.qwenoffline.ai

import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import android.os.Build
import android.provider.OpenableColumns
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val diagnosticPrefs = getSharedPreferences("qwen_diagnostics", MODE_PRIVATE)
        val previousCrash = diagnosticPrefs.getString("last_crash", "").orEmpty()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            diagnosticPrefs.edit()
                .putString("last_crash", error.stackTraceToString())
                .putString("last_crash_thread", thread.name)
                .commit()
            previousHandler?.uncaughtException(thread, error)
        }
        setContent { QwenOfflineStudio(previousCrash) }
    }
}

private enum class StudioScreen(val title: String) {
    HOME("خانه"), CHAT("گفت‌وگو"), VAULT("کتابخانه"), STUDIO("استودیو"), DEVICE("آزمایشگاه"), TOOLS("ابزارها")
}

private enum class StudioTab(val label: String) { BOARD("تخته"), MOTION("انیمیشن"), PROJECTS("پروژه‌ها") }

internal data class BoardStroke(val points: List<Offset>, val color: Color, val width: Float)
private data class ChatMessage(val id: Long, val isUser: Boolean, val text: String)

private val Night = Color(0xFF090E1B)
private val Panel = Color(0xFF121B2D)
private val PanelRaised = Color(0xFF19253A)
private val Accent = Color(0xFF8A7CFF)
private val Cyan = Color(0xFF55D8E8)
private val Muted = Color(0xFF9BAAC3)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QwenOfflineStudio(previousCrash: String) {
    val context = LocalContext.current
    var screen by remember { mutableStateOf(StudioScreen.HOME) }
    var studioTab by remember { mutableStateOf(StudioTab.BOARD) }
    var modelName by remember { mutableStateOf("هیچ مدلی انتخاب نشده") }
    var modelUri by remember { mutableStateOf<Uri?>(null) }
    var mmprojName by remember { mutableStateOf("اختیاری — برای ورودی تصویری") }
    var workspaceName by remember { mutableStateOf("پوشه‌ای انتخاب نشده") }
    var targetRate by remember { mutableFloatStateOf(12f) }
    var contextTokens by remember { mutableFloatStateOf(4096f) }
    var cpuThreads by remember { mutableFloatStateOf(4f) }
    var batchSize by remember { mutableFloatStateOf(128f) }
    var profile by remember { mutableStateOf(DeviceProfiler.read(context)) }
    var chatInput by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf(Color(0xFF6D63E8)) }
    var brushWidth by remember { mutableFloatStateOf(5f) }
    val boardPersistence = remember { BoardPersistence(context) }
    var strokes by remember { mutableStateOf(boardPersistence.load()) }
    // Immutable document snapshots are managed by a bounded, unit-tested history component.
    val boardHistory = remember { BoardHistory<List<BoardStroke>>(capacity = 40) }
    var activePoints by remember { mutableStateOf(emptyList<Offset>()) }
    var animationPlaying by remember { mutableStateOf(false) }
    var projectNote by remember { mutableStateOf("") }
    var modelStatus by remember { mutableStateOf("موتور محلی آمادهٔ راه‌اندازی است.") }
    var lastErrorDetails by remember { mutableStateOf(previousCrash) }
    var showDiagnosticReport by remember { mutableStateOf(false) }
    var modelLoading by remember { mutableStateOf(false) }
    var modelReady by remember { mutableStateOf(false) }
    var isGenerating by remember { mutableStateOf(false) }
    var benchmarking by remember { mutableStateOf(false) }
    var benchmarkStatus by remember { mutableStateOf("پس از بارگذاری مدل، آزمون را اجرا کن.") }
    val chatMessages = remember { mutableStateListOf<ChatMessage>() }
    val engine = remember { LlamaCppModelEngine(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var generationJob by remember { mutableStateOf<Job?>(null) }
    val vault = remember { KnowledgeVault(context) }
    var vaultSubject by remember { mutableStateOf("عمومی") }
    var vaultSearch by remember { mutableStateOf("") }
    var vaultStatus by remember { mutableStateOf("کتابخانهٔ محلی آماده است.") }
    var vaultDocuments by remember { mutableStateOf<List<VaultDocument>>(emptyList()) }
    var vaultResults by remember { mutableStateOf<List<VaultChunk>>(emptyList()) }

    LaunchedEffect(Unit) { vaultDocuments = vault.listDocuments() }

    // Debounced local autosave: persist completed strokes without blocking the UI thread.
    LaunchedEffect(strokes) {
        delay(350)
        withContext(Dispatchers.IO) { boardPersistence.save(strokes) }
    }

    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            scope.launch {
                vaultStatus = "در حال استخراج و قطعه‌بندی سند روی دستگاه…"
                try {
                    val extracted = DocumentIngestor.extract(context, uri)
                    vault.addDocument(extracted.title, vaultSubject, extracted.mimeType, extracted.sourceUri, extracted.text)
                    vaultDocuments = vault.listDocuments()
                    vaultStatus = "سند «${extracted.title}» به حافظهٔ درس اضافه شد؛ ${extracted.text.length} نویسه استخراج شد."
                } catch (error: Throwable) {
                    vaultStatus = "واردکردن ناموفق: ${error.message ?: error.javaClass.simpleName}"
                }
            }
        }
    }

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            scope.launch {
                if (engine.isLoaded) runCatching { engine.unload() }
                modelReady = false
                modelUri = uri
                modelName = uri.lastPathSegment?.substringAfterLast('/') ?: "فایل GGUF انتخاب شد"
                modelStatus = "فایل انتخاب شد؛ برای شروع، مدل را بارگذاری کن."
            }
        }
    }
    val mmprojPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            mmprojName = uri.lastPathSegment?.substringAfterLast('/') ?: "فایل جانبی تصویری انتخاب شد"
        }
    }
    val workspacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            workspaceName = uri.lastPathSegment ?: "پوشهٔ کاری انتخاب شد"
        }
    }

    val requestedTuning = RuntimeTuning(
        requestedTokensPerSecond = targetRate.toInt(),
        contextTokens = contextTokens.toInt(),
        cpuThreads = cpuThreads.toInt(),
        batchSize = batchSize.toInt()
    )
    val effective = PerformanceGovernor.constrain(requestedTuning, profile)

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            secondary = Cyan,
            background = Night,
            surface = Panel,
            surfaceVariant = PanelRaised,
            onBackground = Color(0xFFF4F6FC),
            onSurface = Color(0xFFF4F6FC),
            onSurfaceVariant = Muted
        )
    ) {
        if (showDiagnosticReport) {
            val report = buildString {
                appendLine("QWEN OFFLINE AI - DIAGNOSTIC REPORT")
                appendLine("Version: 0.4.0-diagnostics")
                appendLine("Engine state: " + engine.currentStateLabel())
                appendLine("Android: " + Build.VERSION.RELEASE + " / SDK " + Build.VERSION.SDK_INT)
                appendLine("Device: " + profile.manufacturer + " " + profile.model)
                appendLine("ABI: " + profile.abi)
                appendLine("RAM: " + profile.availableRamMb + " MB free / " + profile.totalRamMb + " MB total)
                appendLine("Model: " + modelName)
                appendLine("URI: " + (modelUri?.toString() ?: "not selected"))
                val modelSize = modelUri?.let { selectedUri ->
                    runCatching {
                        context.contentResolver.query(selectedUri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getLong(0) else -1L
                        } ?: -1L
                    }.getOrDefault(-1L)
                } ?: -1L
                appendLine("Model size bytes: " + modelSize)
                appendLine("Persisted previous crash: " + if (previousCrash.isBlank()) "no" else "yes")
                appendLine("Loaded: " + modelReady + "; Loading: " + modelLoading)
                appendLine("Status: " + modelStatus)
                appendLine("Last exception:")
                appendLine(if (lastErrorDetails.isBlank()) "No captured exception" else lastErrorDetails)
            }
            AlertDialog(
                onDismissRequest = { showDiagnosticReport = false },
                title = { Text("گزارشگر حرفه‌ای خطا") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("گزارش فنی را کپی کن و برای بررسی بفرست.")
                    Text(report, fontSize = 10.sp, color = Muted, maxLines = 14, overflow = TextOverflow.Ellipsis)
                } },
                confirmButton = { TextButton(onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Qwen diagnostic report", report))
                    Toast.makeText(context, "گزارش کپی شد", Toast.LENGTH_LONG).show()
                }) { Text("کپی گزارش") } },
                dismissButton = { TextButton(onClick = { showDiagnosticReport = false }) { Text("بستن") } }
            )
        }

        Scaffold(
            containerColor = Night,
            topBar = {
                TopAppBar(
                    title = {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text("QWEN OFFLINE AI", fontWeight = FontWeight.Black, fontSize = 17.sp, letterSpacing = 1.1.sp)
                            Text("LOCAL INTELLIGENCE STUDIO", color = Muted, fontSize = 9.sp, letterSpacing = 1.4.sp)
                        }
                    },
                    actions = {
                        IconButton(onClick = { showDiagnosticReport = true }) {
                            Icon(Icons.Default.BugReport, contentDescription = "گزارش خطا", tint = if (lastErrorDetails.isBlank()) Cyan else Color(0xFFFF8B8B))
                        }
                        IconButton(onClick = { profile = DeviceProfiler.read(context); screen = StudioScreen.DEVICE }) {
                            Icon(Icons.Default.Memory, contentDescription = "Device diagnostics", tint = Cyan)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Night)
                )
            },
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF0D1524), contentColor = Color.White) {
                    listOf(
                        StudioScreen.HOME to Icons.Default.Dashboard,
                        StudioScreen.CHAT to Icons.Default.ChatBubbleOutline,
                        StudioScreen.VAULT to Icons.Default.LibraryBooks,
                        StudioScreen.STUDIO to Icons.Default.Draw,
                        StudioScreen.DEVICE to Icons.Default.Speed,
                        StudioScreen.TOOLS to Icons.Default.Extension
                    ).forEach { (item, icon) ->
                        NavigationBarItem(
                            selected = screen == item,
                            onClick = { screen = item },
                            icon = { Icon(icon, contentDescription = item.title) },
                            label = { Text(item.title, fontSize = 10.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.White,
                                selectedTextColor = Cyan,
                                indicatorColor = Accent.copy(alpha = 0.25f),
                                unselectedIconColor = Muted,
                                unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }
        ) { padding ->
            when (screen) {
                StudioScreen.HOME -> HomeScreen(
                    Modifier.padding(padding), modelName, effective, profile,
                    onChat = { screen = StudioScreen.CHAT },
                    onStudio = { screen = StudioScreen.STUDIO },
                    onDevice = { screen = StudioScreen.DEVICE },
                    onTools = { screen = StudioScreen.TOOLS },
                    onModel = { modelPicker.launch(arrayOf("application/octet-stream", "application/x-gguf", "*/*")) }
                )
                StudioScreen.CHAT -> ChatScreen(
                    Modifier.padding(padding), modelName, modelUri != null, mmprojName, chatInput,
                    modelStatus, modelLoading, modelReady, isGenerating, chatMessages,
                    onInput = { chatInput = it },
                    onPick = { modelPicker.launch(arrayOf("application/octet-stream", "application/x-gguf", "*/*")) },
                    onPickMmproj = { mmprojPicker.launch(arrayOf("application/octet-stream", "*/*")) },
                    onLoadModel = {
                        val selected = modelUri
                        if (selected == null) {
                            modelStatus = "ابتدا فایل GGUF را انتخاب کن."
                        } else {
                            scope.launch {
                                modelLoading = true
                                modelStatus = "در حال آماده‌سازی runtime و بارگذاری مدل؛ ممکن است چند دقیقه طول بکشد…"
                                try {
                                    val result = engine.load(selected, effective)
                                    modelReady = result.loaded
                                    modelStatus = result.message
                                } catch (error: Throwable) {
                                    modelReady = false
                                    lastErrorDetails = error.stackTraceToString()
                                    modelStatus = "بارگذاری ناموفق: ${error.message ?: error.javaClass.simpleName}"
                                } finally {
                                    modelLoading = false
                                }
                            }
                        }
                    },
                    onUnload = {
                        scope.launch {
                            runCatching { engine.unload() }
                            modelReady = false
                            modelStatus = "مدل از حافظه خارج شد."
                        }
                    },
                    onSend = { message ->
                        if (modelReady && message.isNotBlank() && !isGenerating) {
                            chatMessages.add(ChatMessage(System.nanoTime(), true, message))
                            chatMessages.add(ChatMessage(System.nanoTime() + 1L, false, ""))
                            isGenerating = true
                            generationJob = scope.launch {
                                try {
                                    val localContext = withContext(Dispatchers.IO) { vault.buildContext(message) }
                                    val groundedPrompt = if (localContext.isBlank()) message else
                                        "از منابع محلی زیر فقط در صورت ارتباط استفاده کن و نام سند را در پاسخ ذکر کن:\n$localContext\n\nپرسش کاربر: $message"
                                    engine.generate(groundedPrompt).collect { token ->
                                        val last = chatMessages.lastIndex
                                        if (last >= 0) chatMessages[last] = chatMessages[last].copy(text = chatMessages[last].text + token)
                                    }
                                } catch (_: CancellationException) {
                                    modelStatus = "تولید پاسخ متوقف شد."
                                } catch (error: Throwable) {
                                    val last = chatMessages.lastIndex
                                    if (last >= 0 && !chatMessages[last].isUser) {
                                        chatMessages[last] = chatMessages[last].copy(text = "خطا: ${error.message ?: "تولید پاسخ ناموفق بود"}")
                                    }
                                } finally {
                                    isGenerating = false
                                }
                            }
                        }
                    },
                    onStop = { generationJob?.cancel() }
                )
                StudioScreen.VAULT -> VaultScreen(
                    Modifier.padding(padding), vaultSubject, vaultSearch, vaultStatus, vaultDocuments, vaultResults,
                    onSubject = { vaultSubject = it },
                    onSearchText = { vaultSearch = it },
                    onImport = { documentPicker.launch(arrayOf("*/*")) },
                    onSearch = {
                        scope.launch {
                            vaultStatus = "در حال جست‌وجو در حافظهٔ محلی…"
                            vaultResults = withContext(Dispatchers.IO) { vault.search(vaultSearch, limit = 12) }
                            vaultStatus = "${vaultResults.size} قطعهٔ مرتبط پیدا شد؛ هنگام پرسش در چت، بازیابی خودکار انجام می‌شود."
                        }
                    },
                    onDelete = { id ->
                        scope.launch {
                            vault.deleteDocument(id)
                            vaultDocuments = vault.listDocuments()
                            vaultStatus = "سند از حافظهٔ محلی حذف شد."
                        }
                    }
                )
                StudioScreen.STUDIO -> StudioScreenContent(
                    Modifier.padding(padding), studioTab, { studioTab = it },
                    strokes, activePoints, selectedColor, brushWidth,
                    onColor = { selectedColor = it }, onWidth = { brushWidth = it },
                    onActive = { activePoints = it },
                    onFinishStroke = { points ->
                        if (points.size > 1) {
                            boardHistory.record(strokes)
                            strokes = strokes + BoardStroke(points, selectedColor, brushWidth)
                        }
                        activePoints = emptyList()
                    },
                    onUndo = {
                        boardHistory.undo(strokes)?.let { strokes = it }
                    },
                    onRedo = {
                        boardHistory.redo(strokes)?.let { strokes = it }
                    },
                    canUndo = boardHistory.canUndo,
                    canRedo = boardHistory.canRedo,
                    onClear = {
                        if (strokes.isNotEmpty()) {
                            boardHistory.record(strokes)
                            strokes = emptyList()
                        }
                        activePoints = emptyList()
                    },
                    animationPlaying = animationPlaying,
                    onPlay = { animationPlaying = !animationPlaying },
                    workspaceName = workspaceName,
                    onWorkspace = { workspacePicker.launch(null) },
                    projectNote = projectNote,
                    onProjectNote = { projectNote = it }
                )
                StudioScreen.DEVICE -> DeviceScreen(
                    Modifier.padding(padding), profile, effective, targetRate, contextTokens, cpuThreads, batchSize,
                    onRefresh = { profile = DeviceProfiler.read(context) },
                    onRate = { targetRate = it },
                    onContext = { contextTokens = it },
                    onThreads = { cpuThreads = it },
                    onBatch = { batchSize = it },
                    benchmarkStatus = benchmarkStatus,
                    benchmarking = benchmarking,
                    onBenchmark = {
                        if (modelReady && !benchmarking) {
                            scope.launch {
                                benchmarking = true
                                benchmarkStatus = "در حال اجرای سه تکرار بنچمارک؛ دستگاه ممکن است گرم شود…"
                                try {
                                    benchmarkStatus = engine.benchmark()
                                } catch (error: Throwable) {
                                    benchmarkStatus = "بنچمارک ناموفق: ${error.message ?: error.javaClass.simpleName}"
                                } finally {
                                    benchmarking = false
                                }
                            }
                        }
                    }
                )
                StudioScreen.TOOLS -> ToolsScreen(Modifier.padding(padding))
            }
        }
    }
}

@Composable
private fun HomeScreen(
    modifier: Modifier,
    modelName: String,
    effective: EffectiveTuning,
    profile: DeviceProfile,
    onChat: () -> Unit,
    onStudio: () -> Unit,
    onDevice: () -> Unit,
    onTools: () -> Unit,
    onModel: () -> Unit
) {
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp)) {
        item {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(
                    Brush.linearGradient(listOf(Color(0xFF3D3B91), Color(0xFF172B4C), Color(0xFF0F6673)))
                ).padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = Color.White.copy(alpha = 0.14f), shape = CircleShape) {
                            Icon(Icons.Default.AutoAwesome, null, tint = Color.White, modifier = Modifier.padding(10.dp).size(22.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("قدرت محلی، کنترل‌شده", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                            Text("مدل، تخته، کد و انیمیشن در یک محیط", color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp)
                        }
                    }
                    Text("Qwen3.5 · 4B · GGUF", color = Color.White.copy(alpha = 0.94f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onModel, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF24245B))) {
                            Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(6.dp)); Text("افزودن مدل")
                        }
                        OutlinedButton(onClick = onChat, border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.55f)), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                            Text("رفتن به چت")
                        }
                    }
                }
            }
        }
        item {
            SectionTitle("وضعیت سامانه", "وضعیت فعلی runtime و منابع دستگاه")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("مدل", if (modelName == "هیچ مدلی انتخاب نشده") "انتخاب نشده" else "انتخاب شد", Icons.Default.Memory, Modifier.weight(1f))
                MetricCard("RAM آزاد", "${profile.availableRamMb / 1024} GB", Icons.Default.Memory, Modifier.weight(1f))
                MetricCard("سرعت هدف", "${effective.tuning.requestedTokensPerSecond} tok/s", Icons.Default.Speed, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (effective.modelMayNotFit) Icons.Default.WarningAmber else Icons.Default.Shield, null, tint = if (effective.modelMayNotFit) Color(0xFFFFC46B) else Cyan)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (effective.modelMayNotFit) "حافظه نیاز به بررسی دارد" else "محافظ منابع فعال", fontWeight = FontWeight.SemiBold)
                        Text(effective.reason, color = Muted, fontSize = 11.sp)
                    }
                }
            }
        }
        item { SectionTitle("ورود سریع", "ابزارهای اصلی استودیو") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FeatureCard("تختهٔ هوشمند", "رسم و ایده‌پردازی", Icons.Default.Draw, Modifier.weight(1f), onStudio)
                    FeatureCard("استودیوی انیمیشن", "حرکت و زمان‌بندی", Icons.Default.Animation, Modifier.weight(1f), onStudio)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FeatureCard("آزمایشگاه دستگاه", "حافظه و حرارت", Icons.Default.Speed, Modifier.weight(1f), onDevice)
                    FeatureCard("کتابخانهٔ اتصال‌ها", "۱۵ مرجع فنی", Icons.Default.Extension, Modifier.weight(1f), onTools)
                }
            }
        }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.TipsAndUpdates, null, tint = Cyan)
                        Spacer(Modifier.width(8.dp))
                        Text("نکتهٔ عملکرد", fontWeight = FontWeight.Bold)
                    }
                    Text("نرخ توکن بر ثانیه یک هدف است، نه وعده. موتور محلی متصل است؛ نرخ واقعی باید با بنچمارک روی همین دستگاه اندازه‌گیری شود.", color = Muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ChatScreen(
    modifier: Modifier,
    modelName: String,
    hasModel: Boolean,
    mmprojName: String,
    input: String,
    modelStatus: String,
    modelLoading: Boolean,
    modelReady: Boolean,
    isGenerating: Boolean,
    messages: List<ChatMessage>,
    onInput: (String) -> Unit,
    onPick: () -> Unit,
    onPickMmproj: () -> Unit,
    onLoadModel: () -> Unit,
    onUnload: () -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit
) {
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Memory, null, tint = Cyan, modifier = Modifier.size(25.dp))
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text("مدل محلی Qwen", fontWeight = FontWeight.Bold)
                        Text(modelName, color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = onPick) { Text(if (hasModel) "تغییر فایل" else "انتخاب GGUF") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onLoadModel, enabled = hasModel && !modelLoading && !modelReady, modifier = Modifier.weight(1f)) {
                        Text(if (modelLoading) "در حال بارگذاری…" else "بارگذاری مدل")
                    }
                    OutlinedButton(onClick = onUnload, enabled = modelReady) { Text("تخلیهٔ حافظه") }
                }
                Text(modelStatus, color = if (modelReady) Cyan else Muted, fontSize = 10.sp)
            }
        }
        Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().clickable(onClick = onPickMmproj)) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Image, null, tint = Accent)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("فایل جانبی تصویری (mmproj)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text("$mmprojName · مسیر تحلیل تصویر هنوز به runtime متصل نشده", fontSize = 9.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text("انتخاب", color = Cyan, fontSize = 10.sp)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Forum, null, tint = Accent, modifier = Modifier.size(38.dp))
                        Text("گفت‌وگوی کاملاً محلی", fontWeight = FontWeight.Bold)
                        Text(if (modelReady) "مدل بارگذاری شده؛ پیام بفرست." else "فایل Qwen3.5-4B-Q4_K_M.gguf را انتخاب و بارگذاری کن.", color = Muted, fontSize = 11.sp)
                    }
                }
            }
            items(messages, key = { it.id }) { message ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start) {
                    Surface(
                        color = if (message.isUser) Color(0xFF2C3560) else PanelRaised,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.widthIn(max = 320.dp)
                    ) {
                        Text(message.text.ifBlank { "در حال تولید پاسخ…" }, Modifier.padding(12.dp), color = Color.White, fontSize = 13.sp)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = onInput,
                modifier = Modifier.weight(1f),
                placeholder = { Text("پیام یا سؤال درسی…") },
                maxLines = 4,
                shape = RoundedCornerShape(16.dp)
            )
            if (isGenerating) {
                IconButton(onClick = onStop) { Icon(Icons.Default.StopCircle, "توقف", tint = Color(0xFFFF8B8B)) }
            } else {
                IconButton(onClick = { if (input.isNotBlank()) { onSend(input.trim()); onInput("") } }, enabled = modelReady && input.isNotBlank()) {
                    Icon(Icons.Default.Send, "ارسال", tint = if (modelReady) Cyan else Muted)
                }
            }
        }
        Text("استنتاج متن با مدل محلی انجام می‌شود؛ برای نخستین بار بارگذاری مدل ممکن است زمان‌بر باشد.", color = Muted, fontSize = 9.sp)
    }
}

@Composable
private fun StudioScreenContent(
    modifier: Modifier,
    selectedTab: StudioTab,
    onTab: (StudioTab) -> Unit,
    strokes: List<BoardStroke>,
    activePoints: List<Offset>,
    selectedColor: Color,
    brushWidth: Float,
    onColor: (Color) -> Unit,
    onWidth: (Float) -> Unit,
    onActive: (List<Offset>) -> Unit,
    onFinishStroke: (List<Offset>) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onClear: () -> Unit,
    animationPlaying: Boolean,
    onPlay: () -> Unit,
    workspaceName: String,
    onWorkspace: () -> Unit,
    projectNote: String,
    onProjectNote: (String) -> Unit
) {
    Column(modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScrollableTabRow(selectedTabIndex = selectedTab.ordinal, containerColor = Night, contentColor = Cyan, edgePadding = 0.dp) {
            StudioTab.values().forEachIndexed { index, tab ->
                Tab(selected = selectedTab.ordinal == index, onClick = { onTab(tab) }, text = { Text(tab.label) }, selectedContentColor = Cyan, unselectedContentColor = Muted)
            }
        }
        when (selectedTab) {
            StudioTab.BOARD -> BoardStudio(
                strokes, activePoints, selectedColor, brushWidth,
                onColor, onWidth, onActive, onFinishStroke, onUndo, onRedo, canUndo, canRedo, onClear
            )
            StudioTab.MOTION -> AnimationStudio(animationPlaying, onPlay)
            StudioTab.PROJECTS -> ProjectStudio(workspaceName, onWorkspace, projectNote, onProjectNote)
        }
    }
}

@Composable
private fun BoardStudio(
    strokes: List<BoardStroke>, activePoints: List<Offset>, selectedColor: Color, brushWidth: Float,
    onColor: (Color) -> Unit, onWidth: (Float) -> Unit,
    onActive: (List<Offset>) -> Unit, onFinishStroke: (List<Offset>) -> Unit,
    onUndo: () -> Unit, onRedo: () -> Unit, canUndo: Boolean, canRedo: Boolean, onClear: () -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("تختهٔ هوشمند", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("بوم محلی · آمادهٔ اتصال به تحلیل Qwen", color = Muted, fontSize = 10.sp)
            }
            IconButton(onClick = onUndo, enabled = canUndo) { Icon(Icons.Default.Undo, "بازگردانی", tint = if (canUndo) Color.White else Muted) }
            IconButton(onClick = onRedo, enabled = canRedo) { Icon(Icons.Default.Redo, "انجام دوباره", tint = if (canRedo) Cyan else Muted) }
            IconButton(onClick = onClear, enabled = strokes.isNotEmpty()) { Icon(Icons.Default.DeleteOutline, "پاک‌کردن تخته", tint = Muted) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(Color(0xFF6D63E8), Color(0xFF55D8E8), Color(0xFFFFB86B), Color(0xFFFF6B8A), Color.White).forEach { color ->
                Box(Modifier.size(25.dp).clip(CircleShape).background(color).border(if (selectedColor == color) 2.dp else 0.dp, Color.White, CircleShape).clickable { onColor(color) })
            }
            Spacer(Modifier.weight(1f))
            Text("قلم ${brushWidth.toInt()} px", color = Muted, fontSize = 10.sp)
        }
        Slider(value = brushWidth, onValueChange = onWidth, valueRange = 2f..14f)
        Card(Modifier.weight(1f).fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFF))) {
            Canvas(Modifier.fillMaxSize().pointerInput(strokes, selectedColor, brushWidth) {
                var collectedPoints = emptyList<Offset>()
                detectDragGestures(
                    onDragStart = { start -> collectedPoints = listOf(start); onActive(collectedPoints) },
                    onDrag = { change, _ -> change.consume(); collectedPoints = collectedPoints + change.position; onActive(collectedPoints) },
                    onDragEnd = { onFinishStroke(collectedPoints); collectedPoints = emptyList() }
                )
            }) {
                val grid = 28.dp.toPx()
                for (x in 0..(size.width / grid).toInt()) drawLine(Color(0xFFE9EDF7), Offset(x * grid, 0f), Offset(x * grid, size.height), 1f)
                for (y in 0..(size.height / grid).toInt()) drawLine(Color(0xFFE9EDF7), Offset(0f, y * grid), Offset(size.width, y * grid), 1f)
                (strokes + if (activePoints.isNotEmpty()) listOf(BoardStroke(activePoints, selectedColor, brushWidth)) else emptyList()).forEach { stroke ->
                    if (stroke.points.size > 1) {
                        val path = Path().apply {
                            moveTo(stroke.points.first().x, stroke.points.first().y)
                            stroke.points.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        drawPath(path, stroke.color, style = Stroke(width = stroke.width, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${strokes.size} حرکت قلم", color = Muted, fontSize = 10.sp)
            Text("ذخیره/خروجی در مرحلهٔ بعد", color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun AnimationStudio(playing: Boolean, onPlay: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "demo-motion")
    val travel by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
        label = "travel"
    )
    var frame by remember { mutableFloatStateOf(0f) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("استودیوی انیمیشن", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("پیش‌نمایش Keyframe و Timeline", color = Muted, fontSize = 10.sp)
            }
            Button(onClick = onPlay, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(5.dp)); Text(if (playing) "توقف" else "پیش‌نمایش")
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(Color(0xFF17233A), Color(0xFF25204B)))), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
            Box(
                Modifier.offset(x = if (playing) (travel * 150f - 75f).dp else (frame * 150f - 75f).dp)
                    .size(74.dp).clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Cyan, Accent))),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(30.dp)) }
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text("SCENE 01 · MOTION TEST", color = Color.White.copy(alpha = 0.7f), fontSize = 9.sp, letterSpacing = 1.2.sp)
                Text("پیش‌نمایش حرکت", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Timeline", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("0:00 / 0:04", color = Muted, fontSize = 10.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                    repeat(4) { index ->
                        Box(Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(7.dp)).background(if (index == 0 || index == 3) Accent.copy(alpha = 0.8f) else PanelRaised), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Diamond, null, tint = Color.White, modifier = Modifier.size(13.dp))
                        }
                    }
                }
                Text("چهار نقطهٔ کلیدی نمونه؛ ابزارهای خروجی GIF/MP4 و ویرایش چندلایه باید بعد از انتخاب موتور رندر اضافه شوند.", color = Muted, fontSize = 10.sp)
            }
        }
        Text("برای طراحی انیمیشن پیچیده، Rive و Lottie در کتابخانهٔ ابزارها معرفی شده‌اند؛ این صفحه فعلاً پیش‌نمایش Timeline داخلی است.", color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun ProjectStudio(workspaceName: String, onWorkspace: () -> Unit, note: String, onNote: (String) -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("کارگاه پروژه و کدنویسی", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Surface(color = Panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Icon(Icons.Default.FolderOpen, null, tint = Cyan, modifier = Modifier.size(28.dp))
                Text("Workspace محلی", fontWeight = FontWeight.Bold)
                Text(workspaceName, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Button(onClick = onWorkspace) { Text("انتخاب پوشهٔ پروژه") }
                Text("فقط پوشه‌هایی که خودت انتخاب می‌کنی قابل دسترسی‌اند. ایندکس فایل‌ها، قطعه‌بندی کد و جست‌وجوی نمادها در مرحلهٔ بعد به موتور محلی متصل می‌شود.", color = Muted, fontSize = 11.sp)
            }
        }
        Surface(color = Panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("یادداشت پروژه", fontWeight = FontWeight.Bold)
                OutlinedTextField(value = note, onValueChange = onNote, modifier = Modifier.fillMaxWidth().weight(1f, fill = false), minLines = 5, placeholder = { Text("معماری، TODO یا کد مورد بررسی را اینجا ثبت کن…") })
                Text("این قسمت هنوز ویرایشگر فایل کامل نیست؛ فعلاً یادداشت محلی در حافظهٔ صفحه نگه‌داری می‌شود.", color = Muted, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun DeviceScreen(
    modifier: Modifier,
    profile: DeviceProfile,
    effective: EffectiveTuning,
    requestedRate: Float,
    requestedContext: Float,
    requestedThreads: Float,
    requestedBatch: Float,
    onRefresh: () -> Unit,
    onRate: (Float) -> Unit,
    onContext: (Float) -> Unit,
    onThreads: (Float) -> Unit,
    onBatch: (Float) -> Unit,
    benchmarkStatus: String,
    benchmarking: Boolean,
    onBenchmark: () -> Unit
) {
    LazyColumn(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("آزمایشگاه دستگاه", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text("اندازه‌گیری‌های قابل‌مشاهده توسط Android", color = Muted, fontSize = 10.sp)
                }
                IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, null, tint = Cyan) }
            }
        }
        item { InfoPanel("سخت‌افزار", "${profile.manufacturer} ${profile.model}", Icons.Default.PhoneAndroid) }
        item { InfoPanel("نسخهٔ سیستم و ABI", "${profile.android} · ${profile.abi}", Icons.Default.Android) }
        item { InfoPanel("پردازنده‌های قابل‌استفاده", "${profile.processorCount} logical processors", Icons.Default.Memory) }
        item { InfoPanel("حافظهٔ آزاد", "${profile.availableRamMb / 1024.0} GB از ${profile.totalRamMb / 1024.0} GB", Icons.Default.Storage) }
        item { InfoPanel("باتری", profile.batteryPercent?.let { "$it درصد" } ?: "نامشخص", Icons.Default.BatteryFull) }
        item { InfoPanel("وضعیت حرارتی", thermalLabel(profile.thermalStatus), Icons.Default.Thermostat) }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("تنظیمات اجرای مدل", fontWeight = FontWeight.Bold)
                    Text("هدف سرعت پاسخ: ${requestedRate.toInt()} توکن بر ثانیه", color = Cyan, fontSize = 12.sp)
                    Slider(value = requestedRate, onValueChange = onRate, valueRange = 1f..120f, steps = 118)
                    Text("Context درخواستی: ${requestedContext.toInt()} توکن", color = Muted, fontSize = 11.sp)
                    Slider(value = requestedContext, onValueChange = onContext, valueRange = 512f..16384f, steps = 30)
                    Text("تعداد CPU thread: ${requestedThreads.toInt()} / ${profile.processorCount}", color = Muted, fontSize = 11.sp)
                    if (profile.processorCount > 1) {
                        Slider(value = requestedThreads.coerceIn(1f, profile.processorCount.toFloat()), onValueChange = onThreads, valueRange = 1f..profile.processorCount.toFloat(), steps = (profile.processorCount - 2).coerceAtLeast(0))
                    } else {
                        Text("این دستگاه یک پردازندهٔ منطقی گزارش کرده است.", color = Muted, fontSize = 10.sp)
                    }
                    Text("Batch درخواستی: ${requestedBatch.toInt()}", color = Muted, fontSize = 11.sp)
                    Slider(value = requestedBatch, onValueChange = onBatch, valueRange = 32f..512f, steps = 14)
                    Divider(color = Color.White.copy(alpha = 0.08f))
                    Text("بودجهٔ مؤثر پس از محافظ", fontWeight = FontWeight.Bold)
                    Text("${effective.tuning.cpuThreads} thread · Context ${effective.tuning.contextTokens} · Batch ${effective.tuning.batchSize}", color = Cyan, fontWeight = FontWeight.SemiBold)
                    Text(effective.reason, color = if (effective.modelMayNotFit) Color(0xFFFFC46B) else Muted, fontSize = 11.sp)
                }
            }
        }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("بنچمارک واقعی مدل", fontWeight = FontWeight.Bold)
                    Text("آزمون prefill و token generation با سه تکرار روی همین دستگاه؛ فقط پس از بارگذاری مدل فعال می‌شود.", color = Muted, fontSize = 10.sp)
                    Button(onClick = onBenchmark, enabled = !benchmarking, modifier = Modifier.fillMaxWidth()) {
                        Text(if (benchmarking) "در حال آزمون…" else "اجرای بنچمارک")
                    }
                    Text(benchmarkStatus, color = Cyan, fontSize = 10.sp)
                }
            }
        }
        item {
            Text("محدودیت‌های سیستم", color = Muted, fontSize = 11.sp)
            Text("سرعت قابل‌دستیابی باید با آزمون گرم‌شده و تکرارپذیر سنجیده شود. اپ عادی اندروید نمی‌تواند فرکانس CPU/GPU را به‌دلخواه کنترل کند یا دسترسی NPU را تضمین کند.", color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ToolsScreen(modifier: Modifier) {
    val context = LocalContext.current
    var chosenModules by remember { mutableStateOf(setOf("core", "board", "animation", "workspace")) }
    var variant by remember { mutableStateOf("Debug") }
    val moduleItems = listOf(
        Triple("core", "هستهٔ هوش مصنوعی محلی", "llama.cpp Android binding؛ بارگذاری و تولید متن محلی"),
        Triple("board", "تختهٔ هوشمند", "بوم رسم چندصفحه‌ای پایه؛ توسعهٔ لایه‌ها و خروجی ادامه دارد"),
        Triple("animation", "استودیوی انیمیشن", "Timeline نمونه؛ رندر نهایی در برنامهٔ بعدی"),
        Triple("workspace", "کارگاه کدنویسی", "کتابخانهٔ محلی FTS4 و استخراج PDF/Office/متن"),
        Triple("vision", "ورودی تصویری", "به فایل mmproj و اتصال واقعی vision نیاز دارد"),
        Triple("voice", "صوت و گفتار", "فعلاً در فهرست توسعه؛ فعال نیست")
    )
    fun openUrl(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)) {
        item {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFF322C79), Color(0xFF154A60)))).padding(18.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("APK BUILDER STUDIO", fontWeight = FontWeight.Black, fontSize = 10.sp, letterSpacing = 1.6.sp, color = Cyan)
                    Text("کارخانهٔ ساخت Qwen Offline AI", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Color.White)
                    Text("پروفایل ساخت، ماژول‌ها و منابع رسمی در یک پنل", color = Color.White.copy(alpha = 0.78f), fontSize = 11.sp)
                }
            }
        }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.BuildCircle, null, tint = Cyan)
                        Spacer(Modifier.width(8.dp)); Text("پروفایل بسته‌بندی APK", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Text("${chosenModules.size} ماژول", color = Cyan, fontSize = 10.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Debug", "Release").forEach { option ->
                            FilterChip(selected = variant == option, onClick = { variant = option }, label = { Text(if (option == "Debug") "آزمایشی" else "انتشاری") })
                        }
                    }
                    Text("ماژول‌های موردنظر برای پیکربندی پروژه", color = Muted, fontSize = 11.sp)
                    moduleItems.forEach { (id, title, description) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = id in chosenModules,
                                onCheckedChange = { checked ->
                                    chosenModules = if (checked) chosenModules + id else chosenModules - id
                                },
                                colors = CheckboxDefaults.colors(checkedColor = Accent)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(description, color = Muted, fontSize = 9.sp)
                            }
                        }
                    }
                    Divider(color = Color.White.copy(alpha = 0.08f))
                    Text("خروجی انتخابی: ${if (variant == "Debug") "APK آزمایشی" else "APK انتشاری با امضای مالک"}", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (variant == "Debug") "فرمان ساخت: gradle :app:assembleDebug"
                        else "انتشار نهایی به keystore خصوصی مالک نیاز دارد؛ Workflow فعلی فقط APK آزمایشی می‌سازد.",
                        color = Muted, fontSize = 10.sp
                    )
                    Text("انتخاب ماژول‌ها در این نسخه، پروفایل رابط است و هنوز Gradle را به‌صورت پویا تغییر نمی‌دهد.", color = Muted, fontSize = 9.sp)
                    Button(onClick = { openUrl(if (variant == "Debug") "https://github.com/Boysam2/Qwen-Offline-AI/actions" else "https://developer.android.com/studio/publish/app-signing") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.RocketLaunch, null); Spacer(Modifier.width(7.dp)); Text(if (variant == "Debug") "پنل ساخت APK آزمایشی" else "راهنمای امضا و انتشار APK")
                    }
                    OutlinedButton(onClick = { openUrl("https://developer.android.com/studio/run") }, modifier = Modifier.fillMaxWidth()) {
                        Text("راهنمای ساخت APK در Android Studio")
                    }
                }
            }
        }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("وضعیت مخزن", fontWeight = FontWeight.Bold)
                    Text("Boysam2/Qwen-Offline-AI · main", color = Cyan, fontSize = 11.sp)
                    Text("شاخهٔ main شامل سورس اپ و گردش‌کار ساخت است؛ وضعیت آخرین build را در Actions بررسی کن.", color = Muted, fontSize = 10.sp)
                    OutlinedButton(onClick = { openUrl("https://github.com/Boysam2/Qwen-Offline-AI") }) { Text("باز کردن مخزن") }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("۱۵ مرجع فنی و پروژه", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.weight(1f))
                Text("Official links", color = Muted, fontSize = 9.sp)
            }
        }
        items(ResourceCatalog.links) { resource ->
            Surface(
                color = Panel,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().clickable { openUrl(resource.url) }
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = Accent.copy(alpha = 0.16f), shape = RoundedCornerShape(12.dp)) {
                        Icon(resourceIcon(resource.category), null, tint = Cyan, modifier = Modifier.padding(10.dp).size(22.dp))
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(resource.title, fontWeight = FontWeight.SemiBold)
                        Text(resource.subtitle, color = Muted, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${resource.category} · ${resource.status}", color = Cyan, fontSize = 9.sp)
                    }
                    Icon(Icons.Default.OpenInNew, null, tint = Muted)
                }
            }
        }
        item {
            Text("این‌ها منابع رسمی و گزینه‌های بررسی/اتصال‌اند؛ همهٔ مخازن خارجی داخل APK کپی یا یکپارچه نشده‌اند. برای ادغام باید مجوز، وابستگی‌ها، اندازه و سازگاری اندروید بررسی شود.", color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun VaultScreen(
    modifier: Modifier,
    subject: String,
    query: String,
    status: String,
    documents: List<VaultDocument>,
    results: List<VaultChunk>,
    onSubject: (String) -> Unit,
    onSearchText: (String) -> Unit,
    onImport: () -> Unit,
    onSearch: () -> Unit,
    onDelete: (String) -> Unit
) {
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("حافظهٔ درسی و اسناد", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text("فایل‌ها روی همین دستگاه استخراج، قطعه‌بندی و ایندکس می‌شوند؛ هنگام چت، قطعه‌های مرتبط بازیابی می‌شوند.", color = Muted, fontSize = 11.sp)
        Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = subject, onValueChange = onSubject, modifier = Modifier.fillMaxWidth(), label = { Text("درس / موضوع") }, singleLine = true)
                Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.AddToDrive, null); Spacer(Modifier.width(7.dp)); Text("افزودن فایل به حافظهٔ درس")
                }
                Text("متن، کد، PDF، DOCX، PPTX، XLSX، EPUB و چند قالب متنی پشتیبانی می‌شوند. فایل‌های اسکن‌شده، تصویر، صوت و ویدئو هنوز به OCR/مدل تخصصی جداگانه نیاز دارند.", color = Muted, fontSize = 9.sp)
            }
        }
        OutlinedTextField(value = query, onValueChange = onSearchText, modifier = Modifier.fillMaxWidth(), label = { Text("جست‌وجو در حافظهٔ همهٔ درس‌ها") }, singleLine = true)
        OutlinedButton(onClick = onSearch, enabled = query.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("جست‌وجوی محلی") }
        Text(status, color = Cyan, fontSize = 10.sp)
        Text("اسناد ذخیره‌شده · ${documents.size}", fontWeight = FontWeight.SemiBold)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(documents, key = { it.id }) { document ->
                Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(document.title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${document.subject} · ${document.characterCount} نویسه", color = Muted, fontSize = 9.sp)
                        }
                        IconButton(onClick = { onDelete(document.id) }) { Icon(Icons.Default.DeleteOutline, "حذف سند", tint = Muted) }
                    }
                }
            }
            if (results.isNotEmpty()) {
                item { Text("نتایج جست‌وجو · ${results.size}", fontWeight = FontWeight.SemiBold) }
                items(results, key = { it.rowId }) { chunk ->
                    Surface(color = PanelRaised, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${chunk.subject} · ${chunk.title} · بخش ${chunk.chunkIndex + 1}", color = Cyan, fontSize = 10.sp)
                            Text(chunk.body, color = Color.White, fontSize = 10.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(subtitle, color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun MetricCard(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = modifier) {
        Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(icon, null, tint = Cyan, modifier = Modifier.size(17.dp))
            Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, color = Muted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun FeatureCard(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = modifier.clickable(onClick = onClick)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(24.dp))
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Text(subtitle, color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun InfoPanel(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Surface(color = Panel, shape = RoundedCornerShape(17.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Cyan, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(11.dp))
            Column {
                Text(title, color = Muted, fontSize = 10.sp)
                Text(value, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun resourceIcon(category: String) = when (category) {
    "هوش مصنوعی", "مدل" -> Icons.Default.Memory
    "شتاب‌دهی" -> Icons.Default.Speed
    "تخته" -> Icons.Default.Draw
    "انیمیشن" -> Icons.Default.Animation
    "کدنویسی" -> Icons.Default.Code
    "ساخت APK" -> Icons.Default.Build
    else -> Icons.Default.Extension
}

private fun thermalLabel(status: Int?): String = when (status) {
    null -> "در این نسخه در دسترس نیست"
    0 -> "عادی"
    1 -> "خفیف"
    2 -> "متوسط"
    3 -> "شدید"
    4 -> "بحرانی"
    5 -> "خاموشی اضطراری"
    else -> "نامشخص ($status)"
}
