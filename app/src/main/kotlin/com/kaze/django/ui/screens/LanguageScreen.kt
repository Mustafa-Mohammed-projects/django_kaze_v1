package com.kaze.django.ui.screens

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.kaze.django.ui.theme.CodeTextStyle

fun setLanguage(tag: String) =
    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))

/** Shown once. Bilingual on purpose: no language has been chosen yet. */
@Composable
fun LanguageScreen(onChosen: () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(">_ django_kaze", style = CodeTextStyle, color = MaterialTheme.colorScheme.primary)
        Text("اختر اللغة\nChoose your language", style = MaterialTheme.typography.headlineSmall)
        listOf(Triple("ar", "العربية", "من اليمين إلى اليسار"), Triple("en", "English", "Left to right"))
            .forEach { (tag, title, subtitle) ->
                OutlinedCard(
                    onClick = {
                        onChosen()
                        setLanguage(tag)
                    },
                    modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
    }
}
