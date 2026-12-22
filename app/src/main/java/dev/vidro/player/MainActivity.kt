package dev.vidro.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// Só existe para o Android liberar o acesso às sessões de mídia.
class Listener : NotificationListenerService()

data class Now(
    val title: String, val artist: String, val art: Bitmap?,
    val playing: Boolean, val position: Long, val duration: Long,
    val controls: MediaController.TransportControls
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MaterialTheme(darkColorScheme()) { Player() } }
    }
}

// null = sem permissão. Pair(null) = nada tocando no Spotify.
fun read(context: Context): Pair<Now?, Unit>? {
    val manager = context.getSystemService(MediaSessionManager::class.java)
    val sessions = try {
        manager.getActiveSessions(ComponentName(context, Listener::class.java))
    } catch (e: SecurityException) {
        return null
    }
    val c = sessions.firstOrNull { it.packageName == "com.spotify.music" } ?: return null to Unit
    val m = c.metadata ?: return null to Unit
    val s = c.playbackState
    val playing = s?.state == PlaybackState.STATE_PLAYING
    var position = s?.position ?: 0L
    if (s != null && playing) {
        position += ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
    }
    return Now(
        m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "",
        m.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "",
        m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART),
        playing, position, m.getLong(MediaMetadata.METADATA_KEY_DURATION), c.transportControls
    ) to Unit
}

fun Modifier.glass() = this
    .clip(RoundedCornerShape(32.dp))
    .background(Brush.verticalGradient(listOf(Color.White.copy(.22f), Color.White.copy(.08f))))
    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(.55f), Color.White.copy(.08f))), RoundedCornerShape(32.dp))

fun time(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable
fun Player() {
    val context = LocalContext.current
    var state by remember { mutableStateOf(read(context)) }
    var drag by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(Unit) { while (true) { state = read(context); delay(500) } }
    val now = state?.first

    Box(Modifier.fillMaxSize().background(Color(0xFF17202E))) {
        now?.art?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxSize().blur(70.dp), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(.4f)))
        }
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (state == null) {
                Text("Permita o acesso às notificações para o Vidro ver o que está tocando.", color = Color.White)
                Spacer(Modifier.height(16.dp))
                Button({ context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) {
                    Text("Abrir configurações")
                }
            } else if (now == null) {
                Text("Toque uma música no Spotify e volte aqui.", color = Color.White)
                Spacer(Modifier.height(16.dp))
                Button({
                    context.packageManager.getLaunchIntentForPackage("com.spotify.music")
                        ?.let { context.startActivity(it) }
                }) { Text("Abrir Spotify") }
            } else {
                now.art?.let {
                    Image(
                        it.asImageBitmap(), "Capa",
                        Modifier.weight(1f, fill = false).aspectRatio(1f).clip(RoundedCornerShape(24.dp)),
                        contentScale = ContentScale.Crop
                    )
                }
                Spacer(Modifier.height(24.dp))
                Column(Modifier.fillMaxWidth().glass().padding(24.dp)) {
                    Text(now.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(now.artist, color = Color.White.copy(.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val max = now.duration.coerceAtLeast(1).toFloat()
                    val value = (drag ?: now.position.toFloat()).coerceIn(0f, max)
                    Slider(
                        value = value, valueRange = 0f..max,
                        onValueChange = { drag = it },
                        onValueChangeFinished = { drag?.let { now.controls.seekTo(it.toLong()) }; drag = null },
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White)
                    )
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text(time(value.toLong()), color = Color.White.copy(.7f))
                        Text(time(now.duration), color = Color.White.copy(.7f))
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                        TextButton({ now.controls.skipToPrevious() }) { Text("⏮", color = Color.White, fontSize = 30.sp) }
                        TextButton({ if (now.playing) now.controls.pause() else now.controls.play() }) {
                            Text(if (now.playing) "⏸" else "▶", color = Color.White, fontSize = 38.sp)
                        }
                        TextButton({ now.controls.skipToNext() }) { Text("⏭", color = Color.White, fontSize = 30.sp) }
                    }
                }
            }
        }
    }
}
