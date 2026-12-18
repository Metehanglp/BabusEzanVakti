package com.babus.ezanvakti

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val QURAN_API = "https://ezan-vakti-api.metehangokalp932.workers.dev"
private const val DEFAULT_TRANSLATION_ID = 77
private val QuranGreen = Color(0xFF123B32)
private val QuranGold = Color(0xFFD5A64A)

data class QuranSurah(
    val number: Int,
    val name: String,
    val arabicName: String,
    val ayahCount: Int
)

data class QuranWord(val arabic: String, val translation: String, val audioUrl: String)
data class QuranAyah(
    val number: Int,
    val key: String,
    val translation: String,
    val arabic: String,
    val words: List<QuranWord>
)

private suspend fun quranJson(path: String): JSONObject = withContext(Dispatchers.IO) {
    val connection = (URL(QURAN_API + path).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15000
        readTimeout = 25000
        setRequestProperty("Accept", "application/json")
    }
    try {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        if (code !in 200..299) {
            val message = runCatching { JSONObject(body).optString("error") }.getOrNull()
            throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Sunucu HTTP $code yanıtı verdi.")
        }
        JSONObject(body)
    } finally {
        connection.disconnect()
    }
}

private suspend fun loadQuranSurahs(): List<QuranSurah> {
    val root = quranJson("/quran/chapters?language=tr")
    val data = root.optJSONArray("chapters")
        ?: root.optJSONArray("chapter")
        ?: throw IllegalStateException("Sure listesi sunucudan beklenen biçimde gelmedi.")
    return (0 until data.length()).map { i ->
        val item = data.getJSONObject(i)
        val translatedName = item.optJSONObject("translated_name")?.optString("name").orEmpty()
        QuranSurah(
            number = item.optInt("id", i + 1),
            name = item.optString("name_simple").ifBlank { translatedName.ifBlank { "Sure ${i + 1}" } },
            arabicName = item.optString("name_arabic"),
            ayahCount = item.optInt(" verses_count", item.optInt("verses_count"))
        )
    }
}

private suspend fun loadQuranSurah(number: Int, page: Int): Pair<List<QuranAyah>, Int> {
    val root = quranJson(
        "/quran/verses?chapter=$number&page=$page&per_page=50&words=true&language=tr&translations=$DEFAULT_TRANSLATION_ID"
    )
    val data = root.optJSONArray("verses")
        ?: throw IllegalStateException("Ayet listesi sunucudan beklenen biçimde gelmedi.")
    val result = (0 until data.length()).map { i ->
        val verse = data.getJSONObject(i)
        val wordsJson = verse.optJSONArray("words")
        val words = if (wordsJson == null) emptyList() else (0 until wordsJson.length()).mapNotNull { wi ->
            val word = wordsJson.getJSONObject(wi)
            if (word.optString("char_type_name") == "end") return@mapNotNull null
            val arabic = word.optString("text_uthmani").ifBlank { word.optString("text") }.trim()
            val translation = word.optJSONObject("translation")?.optString("text").orEmpty().trim()
            if (arabic.isBlank()) null else QuranWord(arabic, translation, word.optString("audio_url").takeIf { it.isNotBlank() && it != "null" }.orEmpty())
        }
        val translationArray = verse.optJSONArray("translations")
        val translation = if (translationArray != null && translationArray.length() > 0) {
            translationArray.getJSONObject(0).optString("text")
        } else ""
        val arabic = verse.optString("text_uthmani").ifBlank { words.joinToString(" ") { it.arabic } }
        QuranAyah(
            number = verse.optInt("verse_number"),
            key = verse.optString("verse_key"),
            translation = translation,
            arabic = arabic,
            words = words
        )
    }
    val totalPages = root.optJSONObject("pagination")?.optInt("total_pages", page) ?: page
    return result to totalPages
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
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var showTranslation by remember { mutableStateOf(true) }
    var showWordByWord by remember { mutableStateOf(true) }
    var currentPage by remember { mutableIntStateOf(1) }
    var totalPages by remember { mutableIntStateOf(1) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); player.release() }
    }

    LaunchedEffect(Unit) {
        loading = true
        try {
            surahs = loadQuranSurahs()
            selected = surahs.firstOrNull()
        } catch (e: Exception) {
            error = "Sureler yüklenemedi: ${e.localizedMessage ?: "İnternet bağlantını kontrol et."}"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(selected?.number) {
        val surah = selected ?: return@LaunchedEffect
        loading = true
        loadingMore = false
        error = null
        currentPage = 1
        ayahs = emptyList()
        try {
            val (loaded, pages) = loadQuranSurah(surah.number, 1)
            ayahs = loaded
            totalPages = pages
        } catch (e: Exception) {
            error = "Ayetler yüklenemedi: ${e.localizedMessage ?: "Bağlantını kontrol et."}"
        } finally {
            loading = false
        }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            "Kur'an-ı Kerim",
            color = QuranGreen,
            fontSize = 25.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 18.dp, bottom = 12.dp)
        )
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
            OutlinedTextField(
                value = selected?.let { "${it.number}. ${it.name} — ${it.arabicName}" } ?: "Sure seç",
                onValueChange = {},
                readOnly = true,
                label = { Text("Sure seç") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                surahs.forEach { surah ->
                    DropdownMenuItem(
                        text = { Text("${surah.number}. ${surah.name} • ${surah.ayahCount} ayet") },
                        onClick = { selected = surah; expanded = false }
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Diyanet Türkçe meali", Modifier.weight(1f), color = QuranGreen, fontWeight = FontWeight.Medium)
            Switch(checked = showTranslation, onCheckedChange = { showTranslation = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Kelime kelime meal", Modifier.weight(1f), color = QuranGreen, fontWeight = FontWeight.Medium)
            Switch(checked = showWordByWord, onCheckedChange = { showWordByWord = it })
        }

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = QuranGreen),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Text(selected?.let { "${it.name} • ${it.ayahCount} ayet" } ?: "Sureler yükleniyor", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Diyanet meali • Quran Foundation", color = Color.White.copy(alpha = .75f), fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val surah = selected ?: return@Button
                            val uri = "https://cdn.islamic.network/quran/audio-surah/128/ar.alafasy/${surah.number}.mp3"
                            player.setMediaItem(MediaItem.fromUri(uri))
                            player.prepare()
                            player.play()
                        },
                        enabled = selected != null,
                        colors = ButtonDefaults.buttonColors(containerColor = QuranGold)
                    ) {
                        Icon(Icons.Default.PlayArrow, null, tint = QuranGreen)
                        Text("Sureyi dinle", color = QuranGreen)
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

        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(top = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(ayahs, key = { it.key }) { ayah ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            "${ayah.number}. Ayet",
                            color = QuranGold,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            ayah.arabic,
                            Modifier.fillMaxWidth(),
                            color = QuranGreen,
                            fontSize = 25.sp,
                            lineHeight = 43.sp,
                            textAlign = TextAlign.End
                        )
                        if (showWordByWord && ayah.words.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text("Kelime kelime", color = QuranGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ayah.words.forEach { word ->
                                        Column(
                                            modifier = Modifier.widthIn(min = 58.dp).padding(vertical = 5.dp).clickable(enabled = word.audioUrl.isNotBlank()) {
                                                val audioPath = word.audioUrl.removePrefix("/")
                                                player.setMediaItem(MediaItem.fromUri("https://audio.qurancdn.com/$audioPath"))
                                                player.prepare()
                                                player.play()
                                            },
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(word.arabic, color = QuranGreen, fontSize = 21.sp, textAlign = TextAlign.Center)
                                            if (word.audioUrl.isNotBlank()) {
                                                Text("▶ Dinle", color = QuranGold, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            if (word.translation.isNotBlank()) {
                                                Text(word.translation, color = Color(0xFF52645B), fontSize = 11.sp, textAlign = TextAlign.Center)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (showTranslation && ayah.translation.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider(color = Color(0xFFE7F1EB))
                            Spacer(Modifier.height(8.dp))
                            Text(ayah.translation, Modifier.fillMaxWidth(), color = Color(0xFF29352F), fontSize = 15.sp, lineHeight = 23.sp)
                        }
                    }
                }
            }
            if (currentPage < totalPages) {
                item {
                    OutlinedButton(
                        onClick = {
                            if (!loadingMore) {
                                loadingMore = true
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !loadingMore
                    ) {
                        Text(if (loadingMore) "Yükleniyor..." else "Sonraki ayetleri yükle")
                    }
                }
            }
        }

        LaunchedEffect(loadingMore) {
            if (loadingMore) {
                try {
                    val next = currentPage + 1
                    val (more, pages) = loadQuranSurah(selected?.number ?: 1, next)
                    ayahs = ayahs + more
                    currentPage = next
                    totalPages = pages
                } catch (e: Exception) {
                    error = "Devamı yüklenemedi: ${e.localizedMessage ?: "Bağlantını kontrol et."}"
                } finally {
                    loadingMore = false
                }
            }
        }

        Text(
            "Meal: Diyanet İşleri (ID 77). Kelime karşılıkları Quran Foundation verisinden alınır.",
            color = Color.Gray,
            fontSize = 10.sp,
            lineHeight = 14.sp,
            modifier = Modifier.padding(bottom = 8.dp)
        )
    }
}
