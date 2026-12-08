package com.shesafe.app

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun AppLanguageSettingsCard() {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(AppLocaleManager.selectedLanguage(context)) }
    var expanded by remember { mutableStateOf(false) }
    val current = AppLanguagePolicy.languages.firstOrNull { it.tag == selected }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("App language", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
            Text("Choose English or any of the 22 scheduled Indian languages. The app restarts to apply your choice.")
            Button(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(if (selected == AppLanguagePolicy.SYSTEM) "Use device language" else current?.label ?: "Use device language")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = { Text("Use device language") },
                    onClick = {
                        expanded = false
                        selected = AppLanguagePolicy.SYSTEM
                        AppLocaleManager.setLanguage(context, selected)
                        (context as? Activity)?.recreate()
                    }
                )
                AppLanguagePolicy.languages.forEach { language ->
                    DropdownMenuItem(
                        text = { Text(language.label) },
                        onClick = {
                            expanded = false
                            selected = language.tag
                            AppLocaleManager.setLanguage(context, selected)
                            (context as? Activity)?.recreate()
                        }
                    )
                }
            }
            Text("Selected: " + (if (selected == AppLanguagePolicy.SYSTEM) "Device language" else current?.label ?: "Device language"))
        }
    }
}
