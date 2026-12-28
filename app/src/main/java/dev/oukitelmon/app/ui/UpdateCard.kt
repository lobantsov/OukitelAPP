package dev.oukitelmon.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.oukitelmon.app.OukitelApp
import dev.oukitelmon.app.UpdateState

/** Shown at the top of the station screen while a newer version is available. */
@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    val updater = (ctx.applicationContext as OukitelApp).updater
    val state by updater.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { updater.onScreenOpened() }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val s = updater.state.value
        if (s is UpdateState.Ready && updater.canInstall()) ctx.startActivity(updater.installIntent(s.apk))
    }
    fun install(s: UpdateState.Ready) {
        if (updater.canInstall()) ctx.startActivity(updater.installIntent(s.apk))
        else permission.launch(updater.installPermissionIntent())
    }
    LaunchedEffect(state) { (state as? UpdateState.Ready)?.let(::install) }

    val s = state
    if (s is UpdateState.None) return
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (s) {
                UpdateState.None -> {}
                is UpdateState.Available -> {
                    Text("Є нова версія ${s.release.versionName}", fontWeight = FontWeight.SemiBold)
                    if (s.release.notes.isNotEmpty()) Text(s.release.notes, style = MaterialTheme.typography.bodySmall, maxLines = 6)
                    s.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Button(onClick = updater::download, modifier = Modifier.fillMaxWidth()) { Text("Оновити") }
                }
                is UpdateState.Downloading -> {
                    Text("Завантаження ${s.release.versionName}: ${s.percent}%")
                    LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
                is UpdateState.Ready -> {
                    Text("Версія ${s.release.versionName} завантажена", fontWeight = FontWeight.SemiBold)
                    if (!updater.canInstall()) Text(
                        "Android попросить один раз дозволити цій апці встановлювати оновлення.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = { install(s) }, modifier = Modifier.fillMaxWidth()) { Text("Встановити") }
                }
            }
        }
    }
}
