package com.dime.tracker.ui.screens

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dime.tracker.R
import com.dime.tracker.ui.dime.DimeAlertDialog
import com.dime.tracker.ui.dime.DimeTextButton
import com.dime.tracker.ui.theme.BaryaTheme
import com.dime.tracker.ui.dime.appFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The occasional pop-up on opening the app. When it shows is up to `CoffeeReminder`. */
@Composable
fun CoffeeAskDialog(onBuy: () -> Unit, onLater: () -> Unit, onNever: () -> Unit) {
    val colors = BaryaTheme.colors
    DimeAlertDialog(
        onDismissRequest = onLater,
        title = { Text("Enjoying Barya?") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            ) {
                Text("☕", style = appFont(52), textAlign = TextAlign.Center)
                Text(
                    "Barya is free, with no ads or subscriptions. If it helps you, you can buy me a coffee. " +
                        "It supports me and helps me continue this project.",
                    style = appFont(17, FontWeight.Medium), color = colors.primaryText, textAlign = TextAlign.Center
                )
                Text(
                    "Tips are optional. Every feature stays free.",
                    style = appFont(15, FontWeight.Medium), color = colors.subtitleText, textAlign = TextAlign.Center
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onNever).heightIn(min = 48.dp).widthIn(min = 160.dp)
                ) { Text("Don't Ask Again", style = appFont(15, FontWeight.Medium), color = colors.subtitleText) }
            }
        },
        dismissButton = { DimeTextButton(onClick = onLater) { Text("Not Now") } },
        confirmButton = { DimeTextButton(onClick = onBuy) { Text("Buy a Coffee") } }
    )
}

/** The GCash QR code. It can be saved, since a phone can't scan its own screen. */
@Composable
fun CoffeeQrDialog(onDismiss: () -> Unit) {
    val colors = BaryaTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val canSave = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    var saving by remember { mutableStateOf(false) }
    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buy Me a Coffee") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            ) {
                Text(
                    "Thank you! Your tip supports me and helps me continue this project.",
                    style = appFont(17, FontWeight.Medium), color = colors.primaryText, textAlign = TextAlign.Center
                )
                // On white in every theme, or scanners can't read it.
                Image(
                    painterResource(R.drawable.coffee_qr),
                    contentDescription = "GCash QR code",
                    modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)).background(Color.White)
                )
                Text("GCash · MA*K JU****E M.", style = appFont(17, FontWeight.SemiBold), color = colors.primaryText, textAlign = TextAlign.Center)
                Text(
                    (if (canSave) "On this phone? Save the QR code, " else "On this phone? Take a screenshot, ") +
                        "then upload it in GCash or another app that accepts InstaPay QR codes. Transfer fees may apply.",
                    style = appFont(15, FontWeight.Medium), color = colors.subtitleText, textAlign = TextAlign.Center
                )
            }
        },
        dismissButton = if (canSave) ({ DimeTextButton(onClick = onDismiss) { Text("Done") } }) else null,
        confirmButton = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) DimeTextButton(
                enabled = !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) { saveQr(context.applicationContext) }
                        Toast.makeText(context, if (saved) "QR code saved to your photos" else "Couldn't save the QR code", Toast.LENGTH_SHORT).show()
                        saving = false
                    }
                }
            ) { Text("Save QR Code") }
            else DimeTextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

/** Puts the QR code in Pictures/Barya. From Android 10 this needs no permission. */
@RequiresApi(Build.VERSION_CODES.Q)
private fun saveQr(context: Context): Boolean {
    val resolver = context.contentResolver
    val uri = runCatching {
        resolver.insert(
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "barya-gcash-qr.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Barya")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        )
    }.getOrNull() ?: return false
    return runCatching {
        context.resources.openRawResource(R.drawable.coffee_qr).use { from ->
            resolver.openOutputStream(uri)!!.use { to -> from.copyTo(to) }
        }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    }.onFailure { runCatching { resolver.delete(uri, null, null) } }.isSuccess
}
