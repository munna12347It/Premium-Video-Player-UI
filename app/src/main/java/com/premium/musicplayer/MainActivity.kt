package com.premium.musicplayer

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.google.common.util.concurrent.MoreExecutors
import androidx.media3.session.SessionToken
import android.content.ComponentName

private val Ink = Color(0xFF09090F)
private val Panel = Color(0xFF171421)
private val Purple = Color(0xFF9B6DFF)
private val Gold = Color(0xFFD4AF37)

data class LocalMedia(val uri: Uri, val title: String, val artist: String, val isVideo: Boolean)

class MainActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)
    private var media by mutableStateOf<List<LocalMedia>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        future.addListener({ controller = future.get() }, MoreExecutors.directExecutor())
        setContent {
            val permissions = if (Build.VERSION.SDK_INT >= 33)
                arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
            else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            var granted by remember { mutableStateOf(permissions.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }) }
            val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                granted = permissions.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
                if (granted) media = scanMedia()
            }
            LaunchedEffect(Unit) { if (granted) media = scanMedia() }
            PremiumApp(media, controller, granted) { launcher.launch(permissions) }
        }
    }

    private fun scanMedia(): List<LocalMedia> {
        val result = mutableListOf<LocalMedia>()
        fun read(uri: Uri, video: Boolean) {
            val projection = if (video)
                arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DISPLAY_NAME)
            else arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST)
            val selection = if (video) null else "${MediaStore.Audio.Media.IS_MUSIC} != 0"
            contentResolver.query(uri, projection, selection, null, "${projection[1]} ASC")?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val title = c.getString(1) ?: c.getString(2) ?: "Unknown"
                    val artist = if (!video) c.getString(2) ?: "Unknown artist" else "Video"
                    result += LocalMedia(ContentUris.withAppendedId(uri, id), title, artist, video)
                }
            }
        }
        read(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, false)
        read(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
        return result
    }

    override fun onDestroy() {
        controller?.release()
        super.onDestroy()
    }
}

@Composable
fun PremiumApp(items: List<LocalMedia>, player: Player?, granted: Boolean, requestPermission: () -> Unit) {
    var tab by remember { mutableStateOf("Home") }
    var selected by remember { mutableStateOf<LocalMedia?>(null) }
    var speed by remember { mutableFloatStateOf(1f) }
    var muted by remember { mutableStateOf(false) }
    var shuffle by remember { mutableStateOf(false) }
    var repeat by remember { mutableIntStateOf(Player.REPEAT_MODE_OFF) }
    var night by remember { mutableStateOf(true) }
    val audio = items.filter { !it.isVideo }
    val videos = items.filter { it.isVideo }
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Purple, secondary = Gold, background = Ink, surface = Panel
    )) {
        Scaffold(containerColor = Ink, bottomBar = {
            NavigationBar(containerColor = Panel) {
                listOf("Home", "Music", "Video", "Settings").forEach { name ->
                    NavigationBarItem(selected = tab == name, onClick = { tab = name },
                        icon = { Icon(when(name) { "Home" -> Icons.Default.Home; "Music" -> Icons.Default.MusicNote; "Video" -> Icons.Default.Movie; else -> Icons.Default.Settings }, null) },
                        label = { Text(name) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Gold, indicatorColor = Purple.copy(alpha=.2f)))
                }
            }
        }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 18.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("♛ PREMIUM", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text("Music Player", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Icon(Icons.Default.Headphones, null, tint = Purple, modifier = Modifier.size(32.dp))
                }
                if (!granted) {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(20.dp)) {
                            Text("Media permission required", color = Color.White)
                            Text("Allow access to find audio and video stored on this device.", color = Color.LightGray)
                            Button(onClick = requestPermission) { Text("Grant access") }
                        }
                    }
                } else {
                    when(tab) {
                        "Home" -> {
                            Text("YOUR LIBRARY", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 12.dp)) {
                                StatCard("Songs", audio.size.toString(), Modifier.weight(1f))
                                StatCard("Videos", videos.size.toString(), Modifier.weight(1f))
                            }
                            Text("Recently available", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            MediaList(items.take(8), player) { selected = it }
                        }
                        "Music" -> { SectionTitle("Music Library"); MediaList(audio, player) { selected = it } }
                        "Video" -> { SectionTitle("Video Library"); MediaList(videos, player) { selected = it } }
                        else -> {
                            SectionTitle("Player Settings")
                            SettingRow("Playback speed", "${speed}x") {
                                speed = when(speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; else -> .5f }
                                player?.setPlaybackSpeed(speed)
                            }
                            SettingRow("Shuffle", if(shuffle) "On" else "Off") { shuffle = !shuffle; player?.shuffleModeEnabled = shuffle }
                            SettingRow("Repeat", when(repeat) { Player.REPEAT_MODE_ONE -> "One"; Player.REPEAT_MODE_ALL -> "All"; else -> "Off" }) {
                                repeat = (repeat + 1) % 3; player?.repeatMode = repeat
                            }
                            SettingRow("Mute", if(muted) "Muted" else "Sound on") { muted = !muted; player?.volume = if(muted) 0f else 1f }
                            SettingRow("Night mode", if(night) "On" else "Off") { night = !night }
                            Text("Equalizer and advanced device audio effects depend on Android device support.", color = Color.Gray, modifier = Modifier.padding(top=12.dp))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                selected?.let { item ->
                    Card(Modifier.fillMaxWidth().padding(bottom = 12.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(14.dp)) {
                            Text("NOW PLAYING", color = Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(item.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text(item.artist, color = Color.LightGray, fontSize = 12.sp)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top=8.dp)) {
                                IconButton(onClick = { player?.seekToPrevious() }) { Icon(Icons.Default.SkipPrevious, null, tint = Gold) }
                                IconButton(onClick = { if(player?.isPlaying == true) player.pause() else player?.play() }) {
                                    Icon(if(player?.isPlaying == true) Icons.Default.PauseCircle else Icons.Default.PlayCircle, null, tint = Purple, modifier = Modifier.size(42.dp))
                                }
                                IconButton(onClick = { player?.seekToNext() }) { Icon(Icons.Default.SkipNext, null, tint = Gold) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable fun SectionTitle(title: String) { Text(title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp)) }

@Composable fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp)) { Text(value, color = Gold, fontSize = 25.sp, fontWeight = FontWeight.Bold); Text(label, color = Color.LightGray) }
    }
}

@Composable fun MediaList(items: List<LocalMedia>, player: Player?, onSelected: (LocalMedia)->Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items) { item ->
            Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).clickable {
                onSelected(item)
                player?.setMediaItem(MediaItem.fromUri(item.uri))
                player?.prepare()
                player?.play()
            }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if(item.isVideo) Icons.Default.Movie else Icons.Default.MusicNote, null, tint = Purple, modifier = Modifier.size(28.dp))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(item.title, color = Color.White, maxLines = 1, fontWeight = FontWeight.SemiBold)
                    Text(item.artist, color = Color.Gray, fontSize = 12.sp)
                }
                Icon(Icons.Default.PlayArrow, null, tint = Gold)
            }
        }
        if(items.isEmpty()) item { Text("No media found on this device.", color = Color.Gray, modifier = Modifier.padding(16.dp)) }
    }
}

@Composable fun SettingRow(title: String, value: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { action() }.padding(vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, modifier = Modifier.weight(1f))
        Text(value, color = Gold, fontWeight = FontWeight.Bold)
        Icon(Icons.Default.ChevronRight, null, tint = Purple)
    }
    HorizontalDivider(color = Color.White.copy(alpha=.08f))
}
