package com.babus.ezanvakti

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.app.AlarmManager
import android.content.Context
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.*

private val FeatureForest = Color(0xFF123B32)
private val FeatureMint = Color(0xFFE7F1EB)
private val FeatureInk = Color(0xFF1D2925)

private fun qiblaBearing(latitude: Double, longitude: Double): Double {
    val kaabaLat = Math.toRadians(21.4225)
    val kaabaLon = Math.toRadians(39.8262)
    val userLat = Math.toRadians(latitude)
    val deltaLon = kaabaLon - Math.toRadians(longitude)
    val y = sin(deltaLon)
    val x = cos(userLat) * tan(kaabaLat) - sin(userLat) * cos(deltaLon)
    return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
}

@Composable
fun QiblaScreen(latitude: Double, longitude: Double, modifier: Modifier = Modifier) {
    val bearing = qiblaBearing(latitude, longitude)
    Column(modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Kıble yönü", color = FeatureForest, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Card(colors = CardDefaults.cardColors(containerColor = FeatureForest), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Explore, null, tint = Color(0xFFD5A64A), modifier = Modifier.size(72.dp))
                Text(String.format(Locale("tr", "TR"), "%.1f°", bearing), color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold)
                Text("Kuzeyden saat yönünde kıble açısı", color = Color.White.copy(alpha = .8f))
            }
        }
        Text("Açı bulunduğun konuma göre hesaplanır. Bu sürüm telefonun pusula sensörüyle oku döndürmez; yönü gerçek kuzey referansıyla kontrol et.", color = FeatureInk, fontSize = 14.sp)
    }
}

@Composable
fun MoreScreen(latitude: Double, longitude: Double, modifier: Modifier = Modifier) {
    var page by remember { mutableStateOf("Menü") }
    Column(modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (page != "Menü") TextButton(onClick = { page = "Menü" }) { Icon(Icons.Default.ArrowBack, null); Text("Geri") }
            Text(if (page == "Menü") "Diğer özellikler" else page, color = FeatureForest, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        when (page) {
            "Menü" -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(listOf("Akıllı dini asistan", "Hafızlık ve ezber modu", "Uyku modu", "Ezan bildirim ayarları", "Ramazan ve dualar")) { item ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(item, Modifier.weight(1f), color = FeatureInk, fontWeight = FontWeight.SemiBold)
                            IconButton(onClick = { page = item }) { Icon(Icons.Default.ChevronRight, null, tint = FeatureForest) }
                        }
                    }
                }
            }
            "Akıllı dini asistan" -> AssistantFeature()
            "Hafızlık ve ezber modu" -> HifzFeature()
            "Uyku modu" -> SleepFeature()
            "Ezan bildirim ayarları" -> NotificationFeature(latitude, longitude)
            else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Ramazan takvimi, sahur/iftar hatırlatmaları ve kaynaklı dua içerikleri için güvenilir içerik paketi gerekiyor.", color = FeatureInk)
                Text("Bu bölümün içerikleri sonraki sürümde eklenecek.", color = Color.Gray, fontSize = 12.sp)
            }
        }
    }
}

private suspend fun requestAssistantAnswer(
    message: String,
    history: List<Pair<String, String>>
): String = withContext(Dispatchers.IO) {
    val connection = (URL("https://ezan-vakti-api.metehangokalp932.workers.dev/ai").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 20000
        readTimeout = 60000
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
        setRequestProperty("Accept", "application/json")
    }
    try {
        val historyJson = JSONArray()
        history.takeLast(10).forEach { (role, text) ->
            historyJson.put(JSONObject().put("role", role).put("text", text))
        }
        val body = JSONObject()
            .put("message", message)
            .put("history", historyJson)
            .toString()
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val responseText = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val response = JSONObject(responseText)
        if (code !in 200..299) {
            throw IllegalStateException(response.optString("error").ifBlank { "Sunucu HTTP $code yanıtı verdi." })
        }
        response.optString("answer").takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Asistan boş yanıt verdi.")
    } finally {
        connection.disconnect()
    }
}

@Composable
fun AssistantFeature() {
    val scope = rememberCoroutineScope()
    val messages = remember { mutableStateListOf<Pair<String, String>>() }
    var question by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = FeatureForest), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Akıllı dini asistan", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("Kur'an, ibadet ve İslam hakkında sorularını Türkçe sorabilirsin.", color = Color.White.copy(alpha = .82f), fontSize = 12.sp)
            }
        }
        if (messages.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = FeatureMint), shape = RoundedCornerShape(14.dp)) {
                Text("Örnek: Seferî namaz nasıl kılınır?\nAsistan emin olmadığı konularda bunu belirtir; dini hükümleri güvenilir kaynaklardan teyit et.", Modifier.padding(14.dp), color = FeatureInk, fontSize = 13.sp)
            }
        }
        LazyColumn(
            Modifier.weight(1f, fill = false).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { (role, text) ->
                val isUser = role == "user"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
                    Card(
                        modifier = Modifier.widthIn(max = 310.dp),
                        colors = CardDefaults.cardColors(containerColor = if (isUser) FeatureForest else FeatureMint),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(if (isUser) "Sen" else "Dini asistan", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (isUser) Color.White.copy(alpha = .75f) else FeatureForest)
                            Spacer(Modifier.height(3.dp))
                            Text(text, color = if (isUser) Color.White else FeatureInk, fontSize = 14.sp, lineHeight = 21.sp)
                        }
                    }
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
        if (loading) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Asistan yanıt hazırlıyor...", color = FeatureForest, fontSize = 12.sp)
            }
        }
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Dini sorun") },
            placeholder = { Text("Sorunu buraya yaz...") },
            minLines = 2,
            maxLines = 4,
            enabled = !loading
        )
        Button(
            onClick = {
                val submitted = question.trim()
                if (submitted.isNotBlank() && !loading) {
                    val priorHistory = messages.toList()
                    messages.add("user" to submitted)
                    question = ""
                    error = null
                    loading = true
                    scope.launch {
                        try {
                            val answer = requestAssistantAnswer(submitted, priorHistory)
                            messages.add("model" to answer)
                        } catch (e: Exception) {
                            error = "Yanıt alınamadı: ${e.localizedMessage ?: "İnternet bağlantını kontrol et."}"
                        } finally {
                            loading = false
                        }
                    }
                }
            },
            enabled = question.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.AutoAwesome, null)
            Spacer(Modifier.width(7.dp))
            Text(if (loading) "Yanıt hazırlanıyor..." else "Soruyu gönder")
        }
        Text("Yanıtlar bilgilendirme amaçlıdır; fetva yerine geçmez. Önemli konuları ehil bir din görevlisine danışarak teyit et.", color = Color.Gray, fontSize = 10.sp, lineHeight = 14.sp)
    }
}

private data class HifzEntry(val title: String, val text: String, val memorized: Boolean = false)

private fun loadHifzEntries(context: Context): List<HifzEntry> {
    val raw = context.getSharedPreferences("ezan_vakti_hifz", Context.MODE_PRIVATE).getString("entries", "[]") ?: "[]"
    return try {
        val array = JSONArray(raw)
        (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            HifzEntry(item.optString("title"), item.optString("text"), item.optBoolean("memorized"))
        }
    } catch (_: Exception) { emptyList() }
}

private fun saveHifzEntries(context: Context, entries: List<HifzEntry>) {
    val array = JSONArray()
    entries.forEach { entry ->
        array.put(JSONObject().put("title", entry.title).put("text", entry.text).put("memorized", entry.memorized))
    }
    context.getSharedPreferences("ezan_vakti_hifz", Context.MODE_PRIVATE)
        .edit().putString("entries", array.toString()).apply()
}

@Composable
fun HifzFeature() {
    val context = LocalContext.current
    var entries by remember { mutableStateOf(loadHifzEntries(context)) }
    var title by remember { mutableStateOf("") }
    var passage by remember { mutableStateOf("") }
    var selectedIndex by remember { mutableIntStateOf(-1) }
    var hidden by remember { mutableStateOf(true) }
    val completed = entries.count { it.memorized }

    fun persist(updated: List<HifzEntry>) {
        entries = updated
        saveHifzEntries(context, updated)
    }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = FeatureForest),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Hafızlık ve ezber", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text("Ezber metinlerini kaydet, gizleyerek tekrar et ve ilerlemeni takip et.", color = Color.White.copy(alpha = .82f), fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Text("$completed / ${entries.size} metin ezberlendi", color = Color(0xFFFFD477), fontWeight = FontWeight.Bold)
                LinearProgressIndicator(
                    progress = { if (entries.isEmpty()) 0f else completed.toFloat() / entries.size },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    color = Color(0xFFD5A64A),
                    trackColor = Color.White.copy(alpha = .2f)
                )
            }
        }

        Text("Yeni ezber metni", color = FeatureForest, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Başlık (ör. Fatiha Suresi)") },
            singleLine = true
        )
        OutlinedTextField(
            value = passage,
            onValueChange = { passage = it },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            maxLines = 6,
            label = { Text("Ayet veya ezber metni") }
        )
        Button(
            onClick = {
                val cleanText = passage.trim()
                if (cleanText.isNotBlank()) {
                    val newEntry = HifzEntry(title.trim().ifBlank { "Ezber metni ${entries.size + 1}" }, cleanText)
                    val updated = entries + newEntry
                    persist(updated)
                    selectedIndex = updated.lastIndex
                    hidden = true
                    title = ""
                    passage = ""
                }
            },
            enabled = passage.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.BookmarkAdd, null)
            Spacer(Modifier.width(7.dp))
            Text("Ezberi kaydet")
        }

        if (entries.isNotEmpty()) {
            Text("Kayıtlı ezberler", color = FeatureForest, fontWeight = FontWeight.Bold)
            Column(
                Modifier.fillMaxWidth().heightIn(max = 170.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                entries.forEachIndexed { index, entry ->
                    Card(
                        onClick = {
                            selectedIndex = index
                            hidden = true
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = if (selectedIndex == index) FeatureMint else Color.White
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.title, color = FeatureInk, fontWeight = FontWeight.SemiBold)
                                Text(if (entry.memorized) "Ezberlendi" else "Devam ediyor", color = if (entry.memorized) FeatureForest else Color.Gray, fontSize = 11.sp)
                            }
                            if (entry.memorized) Icon(Icons.Default.CheckCircle, null, tint = FeatureForest)
                        }
                    }
                }
            }
        }

        if (selectedIndex in entries.indices) {
            val selected = entries[selectedIndex]
            Card(
                colors = CardDefaults.cardColors(containerColor = FeatureMint),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(selected.title, color = FeatureForest, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    if (hidden) {
                        Text("Metin gizli. Ezberinden okumayı dene.", color = FeatureInk)
                    } else {
                        Text(selected.text, color = FeatureInk, fontSize = 20.sp, lineHeight = 32.sp)
                    }
                    OutlinedButton(onClick = { hidden = !hidden }, modifier = Modifier.fillMaxWidth()) {
                        Icon(if (hidden) Icons.Default.Visibility else Icons.Default.VisibilityOff, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (hidden) "Metni göster ve kontrol et" else "Metni gizle, tekrar et")
                    }
                    Button(
                        onClick = {
                            val updated = entries.toMutableList()
                            updated[selectedIndex] = selected.copy(memorized = !selected.memorized)
                            persist(updated)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CheckCircle, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (selected.memorized) "Ezber tamamlandı işaretini kaldır" else "Ezberledim olarak işaretle")
                    }
                    TextButton(
                        onClick = {
                            val updated = entries.toMutableList().also { it.removeAt(selectedIndex) }
                            persist(updated)
                            selectedIndex = -1
                            hidden = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Bu ezberi sil")
                    }
                }
            }
        } else {
            Text("Başlamak için yukarıya bir sure, ayet veya dua metni ekle. Metinlerin cihazında saklanır.", color = Color.Gray, fontSize = 12.sp)
        }
        Text("Not: Ezber metnini güvenilir mushaf veya kaynaktan kontrol ederek ekle.", color = Color.Gray, fontSize = 11.sp)
    }
}

@Composable
fun SleepFeature() {
    var minutes by remember { mutableIntStateOf(15) }
    var endTimeMillis by remember { mutableLongStateOf(0L) }
    var remainingSeconds by remember { mutableLongStateOf(0L) }
    var finished by remember { mutableStateOf(false) }
    val running = endTimeMillis > 0L && remainingSeconds > 0L

    LaunchedEffect(endTimeMillis) {
        if (endTimeMillis > 0L) {
            while (true) {
                val left = ((endTimeMillis - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                remainingSeconds = left
                if (left <= 0L) {
                    endTimeMillis = 0L
                    finished = true
                    break
                }
                delay(250L)
            }
        }
    }

    val displayMinutes = remainingSeconds / 60L
    val displaySeconds = remainingSeconds % 60L

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = FeatureForest),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Bedtime, null, tint = Color(0xFFFFD477), modifier = Modifier.size(42.dp))
                Text("Uyku zamanlayıcısı", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (running) "Uyku süren devam ediyor" else if (finished) "Zamanlayıcı tamamlandı" else "Uyumak istediğin süreyi seç",
                    color = Color.White.copy(alpha = .82f)
                )
                Text(
                    if (running) String.format(Locale("tr", "TR"), "%02d:%02d", displayMinutes, displaySeconds)
                    else String.format(Locale("tr", "TR"), "%02d:00", minutes),
                    color = Color(0xFFFFD477),
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Bold
                )
                if (running) {
                    LinearProgressIndicator(
                        progress = { (remainingSeconds.toFloat() / (minutes * 60f)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = Color(0xFFFFD477),
                        trackColor = Color.White.copy(alpha = .2f)
                    )
                }
            }
        }

        Text("Süre seç", color = FeatureForest, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(15, 30, 45, 60).forEach { value ->
                FilterChip(
                    selected = minutes == value && !running,
                    onClick = {
                        minutes = value
                        endTimeMillis = 0L
                        remainingSeconds = 0L
                        finished = false
                    },
                    label = { Text("$value dk") },
                    enabled = !running
                )
            }
        }

        Button(
            onClick = {
                finished = false
                remainingSeconds = minutes * 60L
                endTimeMillis = System.currentTimeMillis() + minutes * 60_000L
            },
            enabled = !running,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.PlayArrow, null)
            Spacer(Modifier.width(7.dp))
            Text("Zamanlayıcıyı başlat")
        }

        if (running) {
            OutlinedButton(
                onClick = {
                    endTimeMillis = 0L
                    remainingSeconds = 0L
                    finished = false
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Stop, null)
                Spacer(Modifier.width(7.dp))
                Text("Zamanlayıcıyı durdur")
            }
        }

        if (finished) {
            Text("Seçtiğin süre doldu. İyi geceler 🌙", color = FeatureForest, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { finished = false }) { Text("Tamam") }
        }

        Text(
            "Bilgi: Bu sürüm süreyi uygulama açıkken takip eder. Uygulamada henüz Kur'an/ezan ses oynatıcısı bulunmadığı için süre bitince sesi kapatma özelliği, ses oynatıcı eklendiğinde bağlanacaktır. Telefonun diğer uygulamalarındaki sesleri kapatmaz.",
            color = Color.Gray,
            fontSize = 12.sp,
            lineHeight = 18.sp
        )
    }
}

@Composable
fun NotificationFeature(latitude: Double, longitude: Double) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ezan_vakti_data", Context.MODE_PRIVATE) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("prayer_notifications_enabled", false)) }
    var permissionMessage by remember { mutableStateOf("") }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            enabled = true
            PrayerNotificationScheduler.enable(context, latitude, longitude)
            permissionMessage = "Namaz vakti bildirimleri etkinleştirildi."
        } else {
            permissionMessage = "Bildirim izni verilmedi. Android ayarlarından izin verebilirsin."
        }
    }
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Vakit hatırlatmaları", color = FeatureInk, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Namaz vakti bildirimi", color = FeatureInk, fontWeight = FontWeight.SemiBold)
                Text("İmsak, öğle, ikindi, akşam ve yatsı", color = Color.Gray, fontSize = 11.sp)
            }
            Switch(checked = enabled, onCheckedChange = { checked ->
                if (checked) {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        enabled = true
                        PrayerNotificationScheduler.enable(context, latitude, longitude)
                        permissionMessage = "Bildirimler etkin. Vakitler arka planda planlandı."
                    }
                } else {
                    enabled = false
                    PrayerNotificationScheduler.disable(context)
                    permissionMessage = "Namaz vakti bildirimleri kapatıldı."
                }
            })
        }
        if (enabled && !exactAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Text("Dakik bildirim için Android'in Alarmlar ve hatırlatmalar izni gerekiyor. İzin verilmezse bildirimler gecikebilir.", color = FeatureInk, fontSize = 12.sp)
            Button(onClick = {
                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
            }, modifier = Modifier.fillMaxWidth()) { Text("Dakik alarm iznini aç") }
        }
        if (permissionMessage.isNotBlank()) Text(permissionMessage, color = FeatureForest, fontSize = 12.sp)
        Text("Telefon yeniden başlatıldığında vakitler yeniden planlanır. Bildirim, cihazın varsayılan bildirim sesini kullanır; tam ezan kaydı henüz eklenmedi.", color = Color.Gray, fontSize = 12.sp)
    }
}
