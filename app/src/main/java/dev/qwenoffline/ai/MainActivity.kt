package dev.qwenoffline.ai

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Night = Color(0xFF090E1B)
private val Panel = Color(0xFF151F32)
private val Accent = Color(0xFF9B8CFF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Night, surface = Panel)) { StudioHome() } }
    }
}

@Composable
private fun StudioHome() {
    var modelUri by remember { mutableStateOf<Uri?>(null) }
    var prompt by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf("خانه") }
    val points = remember { mutableStateListOf<Offset>() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { modelUri = it }
    Surface(Modifier.fillMaxSize(), color = Night) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("QWEN OFFLINE AI", color = Accent, fontSize = 13.sp)
            Text("استودیوی هوش مصنوعی آفلاین", color = Color.White, fontSize = 24.sp)
            Text("مدل محلی • تختهٔ هوشمند • آزمایشگاه دستگاه", color = Color.LightGray)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("خانه", "چت", "تخته", "آزمایشگاه").forEach { item ->
                    FilterChip(selected = tab == item, onClick = { tab = item }, label = { Text(item) })
                }
            }
            when (tab) {
                "چت" -> {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("مدیریت مدل GGUF", color = Color.White)
                            Text(modelUri?.lastPathSegment ?: "هنوز مدلی انتخاب نشده است", color = Color.LightGray)
                            Button(onClick = { picker.launch(arrayOf("application/octet-stream", "*/*")) }) { Text("انتخاب فایل مدل") }
                            OutlinedTextField(value = prompt, onValueChange = { prompt = it }, label = { Text("پیام شما") }, modifier = Modifier.fillMaxWidth())
                            Text("موتور استنتاج هنوز متصل نشده؛ این نسخه پاسخ ساختگی تولید نمی‌کند.", color = Color(0xFFFFD18A))
                        }
                    }
                }
                "تخته" -> {
                    Text("تختهٔ رسم", color = Color.White)
                    Canvas(Modifier.fillMaxWidth().height(360.dp).background(Color(0xFF101A2B), RoundedCornerShape(18.dp)).pointerInput(Unit) {
                        detectDragGestures(onDragStart = { points.add(it) }, onDrag = { change, _ -> points.add(change.position) })
                    }) {
                        for (i in 1 until points.size) drawLine(Accent, points[i - 1], points[i], strokeWidth = 5f)
                    }
                    OutlinedButton(onClick = { points.clear() }) { Text("پاک کردن تخته") }
                }
                "آزمایشگاه" -> {
                    InfoCard("حالت اجرا", "CPU fallback در نسخهٔ پایه؛ شتاب‌دهی سخت‌افزاری پس از اتصال runtime بررسی می‌شود.")
                    InfoCard("مدل هدف", "Qwen3.5-4B-Q4_K_M.gguf — حجم تقریبی ۳٫۰۳ گیگابایت؛ مدل داخل APK قرار نمی‌گیرد.")
                    InfoCard("ایمنی منابع", "سرعت هدف تضمین نیست. کنترل حرارتی و حافظهٔ اندروید باید رعایت شود.")
                }
                else -> {
                    InfoCard("شروع سریع", "فایل GGUF را از حافظه انتخاب کن؛ مدل روی دستگاه باقی می‌ماند.")
                    InfoCard("وضعیت پروژه", "رابط اولیه آماده است. اتصال llama.cpp و آزمون واقعی مدل در مرحلهٔ بعد قرار دارد.")
                    InfoCard("حریم خصوصی", "هیچ API ابری یا کلید پولی در این پایه تنظیم نشده است.")
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("نسخهٔ پایهٔ توسعه — هنوز APK نهایی نیست", color = Color.Gray, fontSize = 12.sp)
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = Accent, fontSize = 16.sp)
            Text(body, color = Color.White)
        }
    }
}
