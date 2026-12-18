package com.babus.ezanvakti

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.data.DateComponents
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.Madhab
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private val Forest = Color(0xFF123B32)
private val Mint = Color(0xFFE7F1EB)
private val Gold = Color(0xFFD5A64A)
private val Ink = Color(0xFF1D2925)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BabusApp() }
    }
}

data class Prayer(val name: String, val time: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

@Composable
fun BabusApp() {
    val context = LocalContext.current
    var latitude by remember { mutableDoubleStateOf(40.3167) }
    var longitude by remember { mutableDoubleStateOf(36.5500) }
    var city by remember { mutableStateOf("Tokat (başlangıç konumu)") }
    var selectedTab by remember { mutableStateOf(0) }
    val preferences = remember { context.getSharedPreferences("ezan_vakti_data", Context.MODE_PRIVATE) }
    var tasbih by remember { mutableIntStateOf(preferences.getInt("tasbih_count", 0)) }
    var qazaFajr by remember { mutableIntStateOf(preferences.getInt("qaza_fajr", 0)) }
    var qazaDhuhr by remember { mutableIntStateOf(preferences.getInt("qaza_dhuhr", 0)) }
    var qazaAsr by remember { mutableIntStateOf(preferences.getInt("qaza_asr", 0)) }
    var qazaMaghrib by remember { mutableIntStateOf(preferences.getInt("qaza_maghrib", 0)) }
    var qazaIsha by remember { mutableIntStateOf(preferences.getInt("qaza_isha", 0)) }
    val dayKey = remember { SimpleDateFormat("yyyy-MM-dd", Locale("tr", "TR")).format(Date()) }
    val weekKey = remember { SimpleDateFormat("YYYY-'W'ww", Locale("tr", "TR")).format(Date()) }
    var qazaDoneToday by remember { mutableIntStateOf(if (preferences.getString("qaza_today_key", "") == dayKey) preferences.getInt("qaza_done_today", 0) else 0) }
    var qazaDoneWeek by remember { mutableIntStateOf(if (preferences.getString("qaza_week_key", "") == weekKey) preferences.getInt("qaza_done_week", 0) else 0) }
    LaunchedEffect(tasbih, qazaFajr, qazaDhuhr, qazaAsr, qazaMaghrib, qazaIsha, qazaDoneToday, qazaDoneWeek) {
        preferences.edit()
            .putInt("tasbih_count", tasbih)
            .putInt("qaza_fajr", qazaFajr)
            .putInt("qaza_dhuhr", qazaDhuhr)
            .putInt("qaza_asr", qazaAsr)
            .putInt("qaza_maghrib", qazaMaghrib)
            .putInt("qaza_isha", qazaIsha)
            .putString("qaza_today_key", dayKey)
            .putInt("qaza_done_today", qazaDoneToday)
            .putString("qaza_week_key", weekKey)
            .putInt("qaza_done_week", qazaDoneWeek)
            .apply()
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            val client = LocationServices.getFusedLocationProviderClient(context)
            try {
                client.lastLocation.addOnSuccessListener { loc ->
                    if (loc != null) { latitude = loc.latitude; longitude = loc.longitude; city = "Mevcut konum" }
                }
            } catch (_: SecurityException) { }
        }
    }

    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val prayerTimes = remember(latitude, longitude, now / 60_000) {
        val coords = Coordinates(latitude, longitude)
        val params = CalculationMethod.MUSLIM_WORLD_LEAGUE.parameters
        params.fajrAngle = 18.0
        params.ishaAngle = 17.0
        params.madhab = Madhab.HANAFI
        PrayerTimes(coords, DateComponents.from(Date(now)), params)
    }
    val fmt = remember { SimpleDateFormat("HH:mm", Locale("tr", "TR")) }
    val prayers = listOf(
        Prayer("İmsak", fmt.format(prayerTimes.fajr), Icons.Default.NightsStay),
        Prayer("Güneş", fmt.format(prayerTimes.sunrise), Icons.Default.WbSunny),
        Prayer("Öğle", fmt.format(prayerTimes.dhuhr), Icons.Default.WbSunny),
        Prayer("İkindi", fmt.format(prayerTimes.asr), Icons.Default.LightMode),
        Prayer("Akşam", fmt.format(prayerTimes.maghrib), Icons.Default.Brightness3),
        Prayer("Yatsı", fmt.format(prayerTimes.isha), Icons.Default.DarkMode)
    )
    val nextPrayer = listOf(prayerTimes.fajr, prayerTimes.dhuhr, prayerTimes.asr, prayerTimes.maghrib, prayerTimes.isha).firstOrNull { it.time > now }
        ?: PrayerTimes(Coordinates(latitude, longitude), DateComponents.from(Date(now + 86_400_000L)), CalculationMethod.MUSLIM_WORLD_LEAGUE.parameters.apply { fajrAngle = 18.0; ishaAngle = 17.0; madhab = Madhab.HANAFI }).fajr
    val remaining = (nextPrayer.time - now).coerceAtLeast(0)
    val countdown = String.format(Locale("tr"), "%02d:%02d:%02d", remaining / 3_600_000, (remaining / 60_000) % 60, (remaining / 1000) % 60)

    MaterialTheme(colorScheme = lightColorScheme(primary = Forest, secondary = Gold, background = Color(0xFFF7F8F5))) {
        Scaffold(
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Ana sayfa") })
                    NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 }, icon = { Icon(Icons.Default.MenuBook, null) }, label = { Text("Kur'an") })
                    NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 }, icon = { Icon(Icons.Default.Explore, null) }, label = { Text("Kıble") })
                    NavigationBarItem(selected = selectedTab == 3, onClick = { selectedTab = 3 }, icon = { Icon(Icons.Default.Favorite, null) }, label = { Text("İbadet") })
                    NavigationBarItem(selected = selectedTab == 4, onClick = { selectedTab = 4 }, icon = { Icon(Icons.Default.GridView, null) }, label = { Text("Diğer") })
                }
            }, containerColor = Color(0xFFF7F8F5)
        ) { padding ->
            when (selectedTab) {
                0 -> HomeScreen(city, prayers, countdown, onLocation = {
                    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (fine || coarse) {
                        try { LocationServices.getFusedLocationProviderClient(context).lastLocation.addOnSuccessListener { loc -> if (loc != null) { latitude = loc.latitude; longitude = loc.longitude; city = "Mevcut konum" } } } catch (_: SecurityException) { }
                    } else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }, Modifier.padding(padding))
                1 -> QuranScreen(Modifier.padding(padding))
                2 -> QiblaScreen(latitude, longitude, Modifier.padding(padding))
                3 -> WorshipScreen(tasbih, { tasbih++ }, { tasbih = 0 }, listOf("İmsak" to qazaFajr, "Öğle" to qazaDhuhr, "İkindi" to qazaAsr, "Akşam" to qazaMaghrib, "Yatsı" to qazaIsha), qazaDoneToday, qazaDoneWeek, { qazaDoneToday++; qazaDoneWeek++ }, { name, value -> when(name) { "İmsak" -> qazaFajr=value; "Öğle" -> qazaDhuhr=value; "İkindi" -> qazaAsr=value; "Akşam" -> qazaMaghrib=value; "Yatsı" -> qazaIsha=value } }, Modifier.padding(padding))
                else -> MoreScreen(latitude, longitude, Modifier.padding(padding))
            }
        }
    }
}

@Composable
fun HomeScreen(city: String, prayers: List<Prayer>, countdown: String, onLocation: () -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(top = 24.dp, bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Column { Text("Ezan Vakti", color = Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold) }
                IconButton(onClick = onLocation) { Icon(Icons.Default.MyLocation, "Konumumu bul", tint = Forest) }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Forest), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(22.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.LocationOn, null, tint = Gold, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(5.dp)); Text(city, color = Color.White.copy(alpha = .85f), fontSize = 13.sp) }
                    Spacer(Modifier.height(18.dp)); Text("Bir sonraki namaza kalan süre", color = Color.White.copy(alpha = .8f), fontSize = 13.sp)
                    Text(countdown, color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.height(8.dp)); Text("Vakitler Türkiye hesaplama yöntemiyle hesaplanır.", color = Color.White.copy(alpha = .72f), fontSize = 11.sp)
                }
            }
        }
        item { Text("Bugünün namaz vakitleri", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    prayers.forEachIndexed { index, prayer ->
                        Row(Modifier.fillMaxWidth().height(57.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(prayer.icon, null, tint = Forest, modifier = Modifier.size(21.dp)); Spacer(Modifier.width(13.dp)); Text(prayer.name, Modifier.weight(1f), color = Ink, fontWeight = FontWeight.Medium); Text(prayer.time, color = Forest, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        }
                        if (index != prayers.lastIndex) HorizontalDivider(color = Mint)
                    }
                }
            }
        }
        item { Text("Yakında", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { FeatureChip("Kur'an-ı Kerim", Icons.Default.MenuBook, Modifier.weight(1f)); FeatureChip("Zikirmatik", Icons.Default.Favorite, Modifier.weight(1f)) } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { FeatureChip("Kaza takibi", Icons.Default.CheckCircle, Modifier.weight(1f)); FeatureChip("Dini asistan", Icons.Default.AutoAwesome, Modifier.weight(1f)) } }
    }
}

@Composable
fun FeatureChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Mint), shape = RoundedCornerShape(16.dp)) { Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, tint = Forest, modifier = Modifier.size(19.dp)); Spacer(Modifier.width(7.dp)); Text(label, color = Forest, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) } }
}

@Composable
fun WorshipScreen(tasbih: Int, onAdd: () -> Unit, onReset: () -> Unit, qaza: List<Pair<String, Int>>, doneToday: Int, doneWeek: Int, onQazaComplete: () -> Unit, onQazaChange: (String, Int) -> Unit, modifier: Modifier = Modifier) {
    val totalRemaining = qaza.sumOf { it.second }
    LazyColumn(modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(top = 18.dp, bottom = 24.dp)) {
        item { Text("İbadet takipçisi", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Forest) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Forest), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("ZİKİRMATİK", color = Color.White.copy(alpha = .8f), letterSpacing = 2.sp)
                    Text(tasbih.toString(), color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Bold)
                    Button(onClick = onAdd, colors = ButtonDefaults.buttonColors(containerColor = Gold), modifier = Modifier.fillMaxWidth()) { Text("ZİKİR EKLE", color = Forest, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = onReset) { Text("Sayacı sıfırla", color = Color.White) }
                }
            }
        }
        item { Text("Kaza namazı takipçisi", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Forest), shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("TOPLAM KALAN KAZA", color = Color.White.copy(alpha = .78f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(totalRemaining.toString(), color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                    HorizontalDivider(color = Color.White.copy(alpha = .22f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column { Text("Bugün kılınan", color = Color.White.copy(alpha = .75f), fontSize = 12.sp); Text(doneToday.toString(), color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold) }
                        Column { Text("Bu hafta kılınan", color = Color.White.copy(alpha = .75f), fontSize = 12.sp); Text(doneWeek.toString(), color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
        item { Text("Her vakit için kalan kaza sayını + ile artır. Bir kaza namazı kıldığında − düğmesine bas; günlük ve haftalık kaydın otomatik güncellenir.", color = Color.Gray, fontSize = 12.sp, lineHeight = 18.sp) }
        items(qaza.size) { index ->
            val (name, count) = qaza[index]
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), color = Ink, fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = { if (count > 0) { onQazaChange(name, count - 1); onQazaComplete() } }) { Icon(Icons.Default.RemoveCircleOutline, null, tint = Forest) }
                    Text(count.toString(), color = Forest, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    IconButton(onClick = { onQazaChange(name, count + 1) }) { Icon(Icons.Default.AddCircleOutline, null, tint = Forest) }
                }
            }
        }
    }
}

@Composable
fun SimpleInfoScreen(title: String, description: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, color = Forest, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp)) { Text(description, Modifier.padding(20.dp), color = Ink, fontSize = 15.sp, lineHeight = 23.sp) }
    }
}
