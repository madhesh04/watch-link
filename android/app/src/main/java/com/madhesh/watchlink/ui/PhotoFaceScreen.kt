package com.madhesh.watchlink.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.madhesh.watchlink.phone.*
import com.madhesh.watchlink.protocol.PhotoStyle
import kotlinx.coroutines.*

@Composable
fun PhotoFacePage(ui: Ui, act: Actions, back: () -> Unit) = Page("Photo face", back) {
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { if (it != null) chosen = it.toString() }
    fun choose() = pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    val files = LocalContext.current.contentResolver
    var failed by remember { mutableStateOf(false) }
    val photo by produceState<Bitmap?>(null, chosen) {
        value = null; failed = false
        val uri = chosen ?: return@produceState
        value = withContext(Dispatchers.IO) { PhotoFace.load(files, Uri.parse(uri)) }
        failed = value == null
    }
    LaunchedEffect(ui.ready) { act.askFaces() }
    NotConnected(ui, "send a face to it")
    if (failed) Problem("This photo could not be opened. Choose another one.")
    val now = photo
    if (now == null) {
        if (chosen == null || failed) {
            Hint("Turn one of your photos into a watch face, with the time on top. The photo goes straight from this phone to the watch.")
            Main("Choose a photo", Modifier.fillMaxWidth(), click = ::choose)
        } else Hint("Opening the photo")
        return@Page
    }
    val face = remember(now) { PhotoFace(now) }
    var crop by remember(now) { mutableStateOf(Crop()) }
    var place by rememberSaveable { mutableStateOf(PhotoStyle.Place.BOTTOM) }
    var ink by rememberSaveable { mutableStateOf(PhotoStyle.Ink.WHITE) }
    var date by rememberSaveable { mutableStateOf(true) }
    var steps by rememberSaveable { mutableStateOf(false) }
    var battery by rememberSaveable { mutableStateOf(false) }
    val style = PhotoStyle(place, date, steps, battery, ink)
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Canvas(Modifier.width(234.dp).aspectRatio(PhotoStyle.WIDTH / PhotoStyle.HEIGHT.toFloat()).clip(RoundedCornerShape(44.dp)).background(Color.Black)
            .pointerInput(now) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val k = Crop.scale(now.width, now.height, crop.zoom) * size.width / PhotoStyle.WIDTH
                    crop = Crop(crop.zoom * zoom, crop.x - pan.x / k / now.width, crop.y - pan.y / k / now.height).within(now.width, now.height)
                }
            }.semantics { contentDescription = "Preview of the face with your photo" }) {
            drawIntoCanvas { it.nativeCanvas.save(); (size.width / PhotoStyle.WIDTH).let { k -> it.nativeCanvas.scale(k, k) }; face.preview(it.nativeCanvas, crop, style); it.nativeCanvas.restore() }
        }
    }
    Hint("Drag the photo to move it.")
    Group {
        Column(Modifier.padding(16.dp, 12.dp)) {
            Text("Zoom")
            Slider(crop.zoom, { crop = crop.copy(zoom = it).within(now.width, now.height) }, Modifier.semantics { contentDescription = "Zoom" }, valueRange = 1f..6f)
        }
    }
    Text("Where the time goes", Modifier.padding(start = 4.dp).semantics { heading() }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    Choice(listOf("Top", "Middle", "Bottom"), place.ordinal) { place = PhotoStyle.Place.entries[it] }
    Text("Colour", Modifier.padding(start = 4.dp).semantics { heading() }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (i in PhotoStyle.Ink.entries) Box(Modifier.size(48.dp).clip(CircleShape).background(Color(i.argb)).border(if (i == ink) 4.dp else 1.dp, if (i == ink) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
            .selectable(i == ink, role = Role.RadioButton) { ink = i }.semantics { contentDescription = i.name.lowercase() }, Alignment.Center) {
            if (i == ink) Box(Modifier.size(12.dp).clip(CircleShape).background(if (i == PhotoStyle.Ink.BLACK) Color.White else Color.Black))
        }
    }
    Group("Also show") {
        SwitchRow("Date", date) { date = it }; Line()
        SwitchRow("Steps", steps) { steps = it }; Line()
        SwitchRow("Battery", battery) { battery = it }
    }
    val scope = rememberCoroutineScope()
    var making by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    if (ui.addingFace != null) {
        Text("Sending the face, ${ui.addingFace}%. Keep the watch close.")
        LinearProgressIndicator({ ui.addingFace / 100f }, Modifier.fillMaxWidth())
    } else if (sent && ui.problem != null) Problem(ui.problem)
    else if (sent && !making) Hint("Done. The face should be showing on the watch now.")
    Main(if (making) "Preparing the face" else "Send to the watch", Modifier.fillMaxWidth(), ui.ready && !ui.busy && !making && ui.addingFace == null) {
        making = true
        scope.launch {
            val file = withContext(Dispatchers.Default) { face.file(crop, style) }
            sent = act.photoFace(file); making = false
        }
    }
    Quiet("Choose another photo", Modifier.fillMaxWidth(), !making, ::choose)
    Hint("The time and date above are examples. Sending can take a few minutes. Each photo face takes up room on the watch; delete old ones under Watch faces.")
}
