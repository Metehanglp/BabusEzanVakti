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

@Composable
fun AssistantFeature() {
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("Sorunu yaz. Bu sürüm çevrimdışı yardımcı ekranıdır; yapay zekâ bağlantısı henüz kurulmadı.") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(value = question, onValueChange = { question = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Dini sorun") })
        Button(onClick = {
            answer = when {
                question.isBlank() -> "Önce bir soru yaz."
                question.contains("abdest", true) -> "Abdest hükümlerinde mezhebe göre ayrıntılar olabilir. Kesin bilgi için güvenilir ilmihal kaynağına veya ehil din görevlisine danış."
                question.contains("namaz", true) -> "Namazla ilgili hükümlerde vakit ve durum ayrıntıları önemlidir. Güvenilir ilmihalden teyit al."
                question.contains("oruç", true) -> "Oruç hükümleri durumun ayrıntısına göre değişebilir. Güvenilir ilmihal veya ehil din görevlisinden teyit al."
                else -> "Canlı yapay zekâ servisi henüz bağlı değil. Yanlış dini bilgi vermemek için kesin hüküm üretmiyorum; güvenilir kaynaktan teyit al."
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Yanıtla") }
        Card(colors = CardDefaults.cardColors(containerColor = FeatureMint)) { Text(answer, Modifier.padding(16.dp), color = FeatureInk) }
        Text("Not: Bu henüz gerçek bir yapay zekâ asistanı değildir; çevrimdışı örnek yanıtlar verir.", color = Color.Gray, fontSize = 12.sp)
    }
}

@Composable
fun HifzFeature() {
    var passage by remember { mutableStateOf("") }
    var hidden by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Ezberlemek istediğin ayeti veya metni buraya ekle.", color = FeatureInk)
        OutlinedTextField(value = passage, onValueChange = { passage = it }, modifier = Modifier.fillMaxWidth(), minLines = 4, label = { Text("Ezber metni") })
        Button(onClick = { hidden = !hidden }, enabled = passage.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(if (hidden) "Metni göster" else "Metni gizle ve ezberle") }
        if (!hidden) Card(colors = CardDefaults.cardColors(containerColor = FeatureMint)) { Text(passage, Modifier.padding(16.dp), color = FeatureInk) }
        else if (passage.isNotBlank()) Text("Metin gizlendi. Ezberini tekrar et; kontrol etmek için Metni göster'e dokun.", color = FeatureForest)
        Text("Metni güvenilir mushaf veya meal kaynağından ekle.", color = Color.Gray, fontSize = 12.sp)
    }
}

@Composable
fun SleepFeature() {
    var minutes by remember { mutableIntStateOf(15) }
    var running by remember { mutableStateOf(false) }
    var remaining by remember { mutableIntStateOf(0) }
    LaunchedEffect(running) {
        while (running && remaining > 0) {
            delay(60_000)
            remaining -= 1
            if (remaining <= 0) running = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Uyku zamanlayıcısı", color = FeatureInk, fontWeight = FontWeight.Bold)
        Text("Süre belirle ve zamanlayıcıyı başlat.", color = FeatureInk)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(15, 30, 45, 60).forEach { value -> OutlinedButton(onClick = { minutes = value; remaining = value; running = false }) { Text("$value dk") } }
        }
        Text(if (running) "Kalan süre: $remaining dakika" else "Seçili süre: $minutes dakika", color = FeatureForest, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Button(onClick = { if (running) running = false else { remaining = minutes; running = true } }, modifier = Modifier.fillMaxWidth()) { Text(if (running) "Durdur" else "Başlat") }
        Text("Bu sürüm başka uygulamalardaki sesi kapatamaz; uygulama içi ses oynatıcı henüz eklenmedi.", color = Color.Gray, fontSize = 12.sp)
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
