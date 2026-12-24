package com.madhesh.watchlink.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.SurfaceTexture
import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.madhesh.watchlink.phone.Shooter
import kotlinx.coroutines.delay

@Composable
fun CameraPage(ui: Ui, act: Actions, back: () -> Unit) {
    if (!ui.canCamera) return Page("Camera", back) {
        Text("Take photos with this phone by tapping the camera button on the watch. Photos are saved on this phone, in Pictures, Watch Link.", lineHeight = 21.sp)
        Main("Allow the camera", Modifier.fillMaxWidth(), click = act::askCamera)
    }
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var problem by remember { mutableStateOf<String?>(null) }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var taken by remember { mutableIntStateOf(0) }
    var flash by remember { mutableStateOf(false) }
    var wait by rememberSaveable { mutableIntStateOf(0) }
    var left by remember { mutableIntStateOf(0) }
    val shooter = remember { Shooter(context) { why, saved -> problem = why; if (saved != null) { photo = saved; taken++ } } }
    val both = remember { shooter.hasBoth() }
    val press = { if (left == 0) { if (wait > 0) left = wait else if (shooter.shoot()) flash = true } }

    LaunchedEffect(left) { if (left > 0) { delay(1000); left--; if (left == 0 && shooter.shoot()) flash = true } }
    LaunchedEffect(flash) { if (flash) { delay(120); flash = false } }
    DisposableEffect(Unit) {
        val activity = context as? Activity
        val before = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { act.shutter(null); shooter.end(); if (before != null) activity.requestedOrientation = before }
    }
    SideEffect { if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) act.shutter(press) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp, 12.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitle("Camera", back)
        if (problem != null) Problem(problem!!)
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4).clip(RoundedCornerShape(16.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
            var texture by remember { mutableStateOf<SurfaceTexture?>(null) }
            AndroidView({ c ->
                TextureView(c).apply {
                    keepScreenOn = true
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) { texture = s }
                        override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) = Unit
                        override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean { shooter.close(); texture = null; return true }
                        override fun onSurfaceTextureUpdated(s: SurfaceTexture) = Unit
                    }
                }
            }, Modifier.fillMaxSize().semantics { contentDescription = "Camera picture" })
            // The camera is given back whenever the page is not on screen.
            DisposableEffect(texture, owner) {
                val watcher = LifecycleEventObserver { _, e ->
                    if (e == Lifecycle.Event.ON_START) { texture?.let { problem = null; shooter.open(it) }; act.shutter(press) }
                    if (e == Lifecycle.Event.ON_STOP) { act.shutter(null); shooter.close() }
                }
                owner.lifecycle.addObserver(watcher)
                onDispose { owner.lifecycle.removeObserver(watcher) }
            }
            if (flash) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.7f)))
            if (left > 0) Text("$left", Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { if (both) TextButton({ problem = null; shooter.flip() }) { Text("Switch camera") } }
            Surface(press, Modifier.size(76.dp).semantics { contentDescription = "Take a photo" }, shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                Box(contentAlignment = Alignment.Center) { Icon(Glyph.Camera, null, Modifier.size(32.dp)) }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { photo?.let { TextButton({ act.openPhoto(it) }) { Text("See photo") } } }
        }
        if (taken > 0) Text(if (taken == 1) "1 photo saved" else "$taken photos saved", Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val waits = listOf(0, 3, 10)
        Choice(waits.map { if (it == 0) "No timer" else "$it seconds" }, waits.indexOf(wait)) { wait = waits[it] }
        Hint(if (ui.ready) "Open Camera on the watch and tap its button. The phone's volume buttons work too." else "Connect the watch to use its button. The phone's volume buttons work too.")
        Hint("Photos are saved in Pictures, Watch Link.")
    }
}
