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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
fun AppLanguageSettingsCard() {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(AppLocaleManager.selectedLanguage(context)) }
    var secondary by remember { mutableStateOf(AppLocaleManager.secondaryLanguage(context)) }
    var primaryExpanded by remember { mutableStateOf(false) }
    var secondaryExpanded by remember { mutableStateOf(false) }
    val current = AppLanguagePolicy.languages.firstOrNull { it.tag == selected }
    val second = AppLanguagePolicy.languages.firstOrNull { it.tag == secondary }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.primary_app_language_title), style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.primary_app_language_description))
            Button(onClick = { primaryExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(if (selected == AppLanguagePolicy.SYSTEM) stringResource(R.string.use_device_language) else current?.label ?: stringResource(R.string.use_device_language))
            }
            DropdownMenu(expanded = primaryExpanded, onDismissRequest = { primaryExpanded = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.use_device_language)) }, onClick = {
                    primaryExpanded = false
                    selected = AppLanguagePolicy.SYSTEM
                    AppLocaleManager.setLanguage(context, selected)
                    (context as? Activity)?.recreate()
                })
                AppLanguagePolicy.languages.forEach { language ->
                    DropdownMenuItem(text = { Text(language.label) }, onClick = {
                        primaryExpanded = false
                        selected = language.tag
                        AppLocaleManager.setLanguage(context, selected)
                        (context as? Activity)?.recreate()
                    })
                }
            }
            Text(stringResource(R.string.secondary_sos_language_title), style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.secondary_sos_language_description))
            Button(onClick = { secondaryExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(if (secondary.isBlank()) stringResource(R.string.no_second_language) else second?.label ?: stringResource(R.string.no_second_language))
            }
            DropdownMenu(expanded = secondaryExpanded, onDismissRequest = { secondaryExpanded = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.no_second_language)) }, onClick = {
                    secondaryExpanded = false
                    secondary = ""
                    AppLocaleManager.setSecondaryLanguage(context, secondary)
                })
                AppLanguagePolicy.languages.forEach { language ->
                    DropdownMenuItem(text = { Text(language.label) }, onClick = {
                        secondaryExpanded = false
                        secondary = language.tag
                        AppLocaleManager.setSecondaryLanguage(context, secondary)
                    })
                }
            }
            Text(stringResource(R.string.primary_language_summary, if (selected == AppLanguagePolicy.SYSTEM) stringResource(R.string.device_language) else current?.label ?: stringResource(R.string.device_language)))
            Text(stringResource(R.string.sos_secondary_language_summary, second?.label ?: stringResource(R.string.language_off)))
        }
    }
}
