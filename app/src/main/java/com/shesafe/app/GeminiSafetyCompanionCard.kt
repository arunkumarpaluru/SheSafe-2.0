package com.shesafe.app
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.firebase.functions.FirebaseFunctions

@Composable
fun GeminiSafetyCompanionCard() {
    var prompt by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("Ask for practical, non-emergency safety guidance. Do not enter identifying or sensitive details.") }
    var status by remember { mutableStateOf("Optional. Sign in and configure the server key to enable Gemini.") }
    var loading by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Gemini safety companion", style = MaterialTheme.typography.titleLarge)
            Text("Optional AI planning guidance. It cannot dispatch SOS or contact emergency services.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(prompt, { prompt = it.take(1200) }, modifier = Modifier.fillMaxWidth(), label = { Text("Ask a safety question") }, minLines = 2, maxLines = 5)
            Button(enabled = prompt.isNotBlank() && !loading, onClick = {
                loading = true
                status = "Requesting guidance securely…"
                FirebaseFunctions.getInstance("asia-south1").getHttpsCallable("generateSafetyGuidance")
                    .call(mapOf("message" to prompt.trim()))
                    .addOnSuccessListener { result ->
                        answer = ((result.getData() as? Map<*, *>)?.get("text") as? String) ?: "No guidance returned."
                        status = "Guidance received. Verify important information independently."
                        loading = false
                    }
                    .addOnFailureListener { error ->
                        status = error.localizedMessage ?: "Unavailable. Check sign-in, App Check and server configuration."
                        loading = false
                    }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (loading) "Thinking…" else "Ask Gemini") }
            Text(answer, style = MaterialTheme.typography.bodyMedium)
            Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelSmall)
            OutlinedButton(onClick = { prompt = ""; answer = "Ask a safety question." }, modifier = Modifier.fillMaxWidth()) { Text("Clear") }
        }
    }
}
