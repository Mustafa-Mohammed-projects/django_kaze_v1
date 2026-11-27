package com.kaze.django.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaze.django.R
import com.kaze.django.domain.Job
import com.kaze.django.engine.EngineHealth
import com.kaze.django.ui.AppViewModel
import com.kaze.django.ui.components.Section
import com.kaze.django.ui.theme.LocalCodeColors

/** Runtime health, independent of whatever project is active. Details go to the terminal log. */
@Composable
fun EngineSection(viewModel: AppViewModel) {
    val health by viewModel.commands.health.collectAsStateWithLifecycle()
    val job by viewModel.commands.status.collectAsStateWithLifecycle()
    Section(stringResource(R.string.engine)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val (label, color) = when (health) {
                EngineHealth.UNKNOWN -> R.string.engine_unknown to MaterialTheme.colorScheme.outline
                EngineHealth.CHECKING -> R.string.engine_checking to LocalCodeColors.current.busy
                EngineHealth.HEALTHY -> R.string.engine_ok to LocalCodeColors.current.running
                EngineHealth.FAILED -> R.string.engine_failed to MaterialTheme.colorScheme.error
            }
            Text(stringResource(label), Modifier.weight(1f), color = color)
            OutlinedButton(enabled = job.running == null, onClick = { viewModel.run(Job.doctor()) }) {
                Text(stringResource(R.string.engine_check))
            }
        }
    }
}
