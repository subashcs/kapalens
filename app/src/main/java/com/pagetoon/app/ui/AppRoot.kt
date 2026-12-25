package com.pagetoon.app.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pagetoon.app.EditorViewModel
import com.pagetoon.app.model.MAX_PANELS

@Composable
fun AppRoot(vm: EditorViewModel) {
    val snackbar = remember { SnackbarHostState() }
    vm.message?.let { text ->
        LaunchedEffect(text) { snackbar.showSnackbar(text); vm.message = null }
    }
    Box(Modifier.fillMaxSize().background(Paper)) {
        when {
            !vm.ready -> Unit
            vm.editing -> EditorScreen(vm, snackbar)
            else -> HomeScreen(vm)
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(bottom = 8.dp))
        vm.busy?.let { label ->
            // Swallows taps while the page is being opened or written.
            Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(null, null) {}, Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(color = Yellow)
                    Text(label, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(vm: EditorViewModel) {
    var confirmNew by remember { mutableStateOf<(() -> Unit)?>(null) }
    val pick = rememberLauncherForActivityResult(PickMultipleVisualMedia(MAX_PANELS)) { vm.startWith(it) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(TakePicture()) { ok -> if (ok) cameraUri?.let { vm.startWith(listOf(it)) } }

    fun start(action: () -> Unit) { if (vm.hasDraft) confirmNew = action else action() }

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxWidth().height(330.dp)) {
            // Halftone sky: dots shrink as they fall, like ink fading on newsprint.
            val gap = 17.dp.toPx()
            var row = 0
            var y = 0f
            while (y < size.height) {
                val r = gap * .56f * (1f - y / size.height)
                var x = if (row % 2 == 0) 0f else gap / 2
                while (x < size.width + gap) { drawCircle(Yellow, r, Offset(x, y)); x += gap }
                y += gap * .5f
                row++
            }
        }
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Pagetoon", Modifier.padding(top = 92.dp), color = Ink, fontSize = 52.sp,
                fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, letterSpacing = (-1.5).sp,
            )
            Text(
                "Turn your photos into a comic page", Modifier.padding(top = 4.dp, bottom = 96.dp),
                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
            )
            Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val shape = RoundedCornerShape(10.dp)
                if (vm.hasDraft) Button(vm::continueDraft, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = shape) {
                    Text("Continue your comic", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
                val choose = { start { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) } }
                if (vm.hasDraft) OutlinedButton(choose, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = shape, border = BorderStroke(2.dp, Ink)) {
                    Text("Start a new comic", color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                } else Button(choose, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = shape) {
                    Text("Choose 1 to 4 photos", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
                OutlinedButton(
                    onClick = {
                        start {
                            val uri = vm.newCameraUri()
                            cameraUri = uri
                            try { camera.launch(uri) } catch (_: ActivityNotFoundException) { vm.message = "No camera app found." }
                        }
                    },
                    Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = shape, border = BorderStroke(2.dp, Ink),
                ) { Text("Take a photo", color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
            }
            Text(
                "Your photos stay on this phone. No account, no ads.", Modifier.padding(top = 20.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
    }
    confirmNew?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmNew = null },
            title = { Text("Start a new comic?") },
            text = { Text("It will replace the comic you're working on. Pictures you've saved to your gallery are kept.") },
            confirmButton = { TextButton({ confirmNew = null; action() }) { Text("Start new") } },
            dismissButton = { TextButton({ confirmNew = null }) { Text("Cancel") } },
        )
    }
}
