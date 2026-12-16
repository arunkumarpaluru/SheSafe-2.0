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
    var secondary by remember { mutableStateOf(AppLocaleManager.secondaryLanguage(context)) }
    var primaryExpanded by remember { mutableStateOf(false) }
    var secondaryExpanded by remember { mutableStateOf(false) }
    val current = AppLanguagePolicy.localizedLanguages.firstOrNull { it.tag == selected }
    val second = AppLanguagePolicy.localizedLanguages.firstOrNull { it.tag == secondary }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Primary app language", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
            Text("Choose a bundled language for navigation and the first SOS message. Some app screens are still in English.")
            Button(onClick = { primaryExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(if (selected == AppLanguagePolicy.SYSTEM) "Use device language" else current?.label ?: "Use device language")
            }
            DropdownMenu(expanded = primaryExpanded, onDismissRequest = { primaryExpanded = false }) {
                DropdownMenuItem(text = { Text("Use device language") }, onClick = {
                    primaryExpanded = false
                    selected = AppLanguagePolicy.SYSTEM
                    AppLocaleManager.setLanguage(context, selected)
                    (context as? Activity)?.recreate()
                })
                AppLanguagePolicy.localizedLanguages.forEach { language ->
                    DropdownMenuItem(text = { Text(language.label) }, onClick = {
                        primaryExpanded = false
                        selected = language.tag
                        AppLocaleManager.setLanguage(context, selected)
                        (context as? Activity)?.recreate()
                    })
                }
            }
            Text("Secondary SOS language", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
            Text("Optional: append a second-language version to emergency SMS messages. It does not change the app screens.")
            Button(onClick = { secondaryExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(if (secondary.isBlank()) "No second language" else second?.label ?: "No second language")
            }
            DropdownMenu(expanded = secondaryExpanded, onDismissRequest = { secondaryExpanded = false }) {
                DropdownMenuItem(text = { Text("No second language") }, onClick = {
                    secondaryExpanded = false
                    secondary = ""
                    AppLocaleManager.setSecondaryLanguage(context, secondary)
                })
                AppLanguagePolicy.localizedLanguages.forEach { language ->
                    DropdownMenuItem(text = { Text(language.label) }, onClick = {
                        secondaryExpanded = false
                        secondary = language.tag
                        AppLocaleManager.setSecondaryLanguage(context, secondary)
                    })
                }
            }
            Text("Primary: " + (if (selected == AppLanguagePolicy.SYSTEM) "Device language" else current?.label ?: "Device language"))
            Text("SOS secondary: " + (second?.label ?: "Off"))
        }
    }
}
