package com.shesafe.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
fun EvidenceCaptureCard() {
    val context = LocalContext.current
    var items by remember { mutableStateOf(EvidenceVault.list(context)) }
    var preview by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    val capture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap == null) {
            status = "No photo was captured."
        } else if (EvidenceVault.savePhoto(context, bitmap)) {
            preview = bitmap
            items = EvidenceVault.list(context)
            status = "Photo encrypted and saved privately on this device."
        } else {
            status = "Could not encrypt or save the photo. It was not retained by SheSafe."
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Evidence capture", style = MaterialTheme.typography.titleLarge)
            Text(
                "Capture a photo only when you choose to. Photos are encrypted with an Android Keystore key and stored in this app's private, non-backed-up storage. Nothing is uploaded or sent to contacts.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = { capture.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                Text("Capture evidence photo")
            }
            preview?.let { bitmap ->
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Most recently captured evidence photo",
                    modifier = Modifier.fillMaxWidth().size(180.dp)
                )
            }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text("Saved photos: ${items.size}", style = MaterialTheme.typography.titleMedium)
            items.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.capturedAt)),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(onClick = {
                        preview = EvidenceVault.loadPhoto(context, item.file)
                        status = if (preview == null) "This photo could not be decrypted. Check device security state." else "Private photo opened."
                    }) { Text("View") }
                    OutlinedButton(onClick = {
                        if (EvidenceVault.delete(context, item.file)) {
                            items = EvidenceVault.list(context)
                            if (items.none { it.file == item.file }) status = "Evidence photo deleted."
                        } else status = "Could not delete this evidence photo."
                    }) { Text("Delete") }
                }
            }
            Text(
                "This feature stores user-initiated photos only. It does not record audio, run in the background, or guarantee admissibility as legal evidence. Keep local laws and personal safety in mind.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
