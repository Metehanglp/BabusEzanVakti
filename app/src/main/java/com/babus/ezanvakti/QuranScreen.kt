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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val QURAN_API = "https://api.alquran.cloud/v1"
private val QuranGreen = Color(0xFF123B32)
private val QuranGold = Color(0xFFD5A64A)

data class QuranSurah(val number: Int, val name: String, val arabicName: String, val ayahCount: Int)
data class QuranAyah(val number: Int, val arabic: String, val translation: String)

private suspend fun quranJson(url: String): JSONObject = withContext(Dispatchers.IO) {
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15000
        readTimeout = 20000
        setRequestProperty("Accept", "application/json")
    }
    try {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        if (code !in 200..299) throw IllegalStateException("İçerik sunucusu HTTP $code yanıtı verdi.")
        JSONObject(body)
    } finally { connection.disconnect() }
}

private suspend fun loadQuranSurahs(): List<QuranSurah> {
    val data = quranJson("$QURAN_API/surah").getJSONArray("data")
    return (0 until data.length()).map { i ->
        val item = data.getJSONObject(i)
        QuranSurah(item.getInt("number"), item.getString("englishName"), item.getString("name"), item.getInt("numberOfAyahs"))
    }
}

private suspend fun loadQuranSurah(number: Int): List<QuranAyah> {
    val editions = quranJson("$QURAN_API/surah/$number/editions/quran-uthmani,tr.diyanet").getJSONArray("data")
    val arabic = editions.getJSONObject(0).getJSONArray("ayahs")
    val turkish = editions.getJSONObject(1).getJSONArray("ayahs")
    return (0 until arabic.length()).map { i ->
        QuranAyah(arabic.getJSONObject(i).getInt("numberInSurah"), arabic.getJSONObject(i).getString("text"), turkish.getJSONObject(i).optString("text", "Meal bulunamadı."))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuranScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember { ExoPlayer.Builder(context).build().apply { repeatMode = Player.REPEAT_MODE_OFF } }
    var surahs by remember { mutableStateOf<List<QuranSurah>>(emptyList()) }
    var ayahs by remember { mutableStateOf<List<QuranAyah>>(emptyList()) }
    var selected by remember { mutableStateOf<QuranSurah?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var showTranslation by remember { mutableStateOf(true) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); player.release() }
    }

    LaunchedEffect(Unit) {
        loading = true
        try { surahs = loadQuranSurahs(); selected = surahs.firstOrNull() }
        catch (e: Exception) { error = "Sure listesi yüklenemedi: ${e.localizedMessage ?: "Bağlantını kontrol et."}" }
        finally { loading = false }
    }
    LaunchedEffect(selected?.number) {
        val surah = selected ?: return@LaunchedEffect
        loading = true
        error = null
        try { ayahs = loadQuranSurah(surah.number) }
        catch (e: Exception) { ayahs = emptyList(); error = "Sure içeriği yüklenemedi: ${e.localizedMessage ?: "İnternet bağlantını kontrol et."}" }
        finally { loading = false }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("Kur'an-ı Kerim", color = QuranGreen, fontSize = 25.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 12.dp))
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
            OutlinedTextField(
                value = selected?.let { "${it.number}. ${it.name} — ${it.arabicName}" } ?: "Sure seç",
                onValueChange = {}, readOnly = true, label = { Text("Sure seç") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                surahs.forEach { surah ->
                    DropdownMenuItem(text = { Text("${surah.number}. ${surah.name} • ${surah.ayahCount} ayet") }, onClick = { selected = surah; expanded = false })
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Türkçe meal", Modifier.weight(1f), color = QuranGreen, fontWeight = FontWeight.Medium)
            Switch(checked = showTranslation, onCheckedChange = { showTranslation = it })
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = QuranGreen), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Text(selected?.let { "${it.name} • ${it.ayahCount} ayet" } ?: "Sure yükleniyor", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Mişari Raşid el-Afasi", color = Color.White.copy(alpha = .75f), fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val surah = selected ?: return@Button
                        val uri = "https://cdn.islamic.network/quran/audio-surah/128/ar.alafasy/${surah.number}.mp3"
                        player.setMediaItem(MediaItem.fromUri(uri)); player.prepare(); player.play()
                    }, enabled = selected != null, colors = ButtonDefaults.buttonColors(containerColor = QuranGold)) {
                        Icon(Icons.Default.PlayArrow, null, tint = QuranGreen); Text("Sureyi dinle", color = QuranGreen)
                    }
                    OutlinedButton(onClick = { if (playing) player.pause() else player.play() }, enabled = player.mediaItemCount > 0) {
                        Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null)
                        Text(if (playing) "Duraklat" else "Devam")
                    }
                    IconButton(onClick = { player.stop() }) { Icon(Icons.Default.Stop, null, tint = Color.White) }
                }
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(ayahs) { ayah ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.End) {
                        Text(ayah.arabic, color = QuranGreen, fontSize = 25.sp, lineHeight = 43.sp, textAlign = TextAlign.End)
                        if (showTranslation) {
                            Spacer(Modifier.height(10.dp))
                            Text(ayah.translation, Modifier.fillMaxWidth(), color = Color(0xFF29352F), fontSize = 15.sp, lineHeight = 23.sp)
                        }
                        Text("• ${ayah.number} •", color = QuranGold, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
        Text("Metin ve meal: AlQuran Cloud (quran-uthmani / tr.diyanet). Ses: AlQuran Cloud CDN. Kelime kelime Türkçe karşılıklar ve çevrimdışı indirme henüz ekli değil.", color = Color.Gray, fontSize = 10.sp, lineHeight = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
    }
}
