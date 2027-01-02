package com.kapalens.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** In-app privacy policy. Play requires this even when colour grading stays on the phone. */
@Composable
fun PrivacyScreen(close: () -> Unit) {
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize().background(Bench).systemBarsPadding()) {
        IconButton(close, Modifier.padding(4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Chalk)
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text("Privacy", color = Chalk, fontSize = 28.sp, fontWeight = FontWeight.Light)
            Spacer(Modifier.height(8.dp))
            Text("Last updated 31 December 2026", color = Dim, fontSize = 14.sp)
            Spacer(Modifier.height(20.dp))
            PRIVACY.forEach { (title, body) ->
                Text(title, color = Chalk, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Text(body, color = Dim, fontSize = 15.sp, lineHeight = 22.sp)
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

private val PRIVACY = listOf(
    "Who we are" to
        "Kapalens is a photo editor for Android. Colour grading, filters, crop, text, and local adjustments run on this phone. There is no Kapalens account, and Kapalens itself has no ads or analytics.",
    "Photos you edit" to
        "When you choose or take a photo, Kapalens keeps a private copy on this phone so you can edit it. Drafts stay on the phone. Saved pictures go to your gallery only when you tap Save. Sharing uses the Android share sheet you pick. Kapalens does not upload those editing photos to a Kapalens server.",
    "Camera details" to
        "If Keep camera details is on, Save can copy the date, camera, lens, exposure, author, and copyright into the finished picture. Location is never included.",
    "Superhero cartoon" to
        "If you use Superhero cartoon, Kapalens sends that one photo over HTTPS to free public cartoon models hosted on Hugging Face Spaces. Those services receive the photo so they can return a cartoon. Kapalens does not keep a copy on a Kapalens server. If the models are busy or offline, Kapalens draws the look on this phone and does not need the network for that fallback. You can cancel, discard the result, or skip this feature and still edit photos.",
    "Document scanner" to
        "On Android, Scan document uses Google ML Kit Document Scanner via Google Play services. Google Play services downloads the scanner models, logic, and interface on first use and may collect device and app information, device or per-installation identifiers, performance metrics, event types, and error codes for Google diagnostics and usage analytics. Scanned images and document content are not collected by ML Kit. Kapalens clean-up modes and PDF/JPEG export run on this phone.",
    "Sign PDF" to
        "Sign PDF opens a PDF on this phone, places visual ink signatures you draw or import, and exports a signed PDF here. The PDF and signature stamps are not uploaded.",
    "What we do not collect" to
        "Kapalens does not ask for your name, email, contacts, precise location, or advertising ID. It does not sell photos or other personal data.",
    "Network" to
        "Network access is used when you start Superhero cartoon and a free public model is tried. On Android, Google Play services may also download the ML Kit scanner and send diagnostics when you use Scan document. Sign PDF and other editing stay on the phone.",
    "Your choices" to
        "You can remove a draft from Home, discard a cartoon, turn camera details off in Settings, and uninstall the app to delete the private copies Kapalens stored. Photos already saved to your gallery stay until you delete them there.",
    "Children" to
        "Kapalens is meant for photographers. It is not directed at children.",
    "Contact" to
        "Questions about this policy can go to the developer contact on the Kapalens Google Play listing.",
)
