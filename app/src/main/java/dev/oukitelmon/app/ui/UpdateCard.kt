package dev.oukitelmon.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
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

    UpdateCardContent(state, updater.canInstall(), updater::download, ::install)
}

@Composable
internal fun UpdateCardContent(s: UpdateState, canInstall: Boolean, onDownload: () -> Unit, onInstall: (UpdateState.Ready) -> Unit) {
    if (s is UpdateState.None) return
    val c = AppTheme.colors
    Group {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (s) {
                UpdateState.None -> {}
                is UpdateState.Available -> {
                    Text("Є нова версія ${s.release.versionName}", style = AppType.headline, color = c.label)
                    if (s.release.notes.isNotEmpty()) Text(s.release.notes, style = AppType.subhead, color = c.secondaryLabel, maxLines = 6, overflow = TextOverflow.Ellipsis)
                    s.error?.let { Text(it, style = AppType.subhead, color = c.redText) }
                    CapsuleButton("Оновити", onDownload, Modifier.fillMaxWidth())
                }
                is UpdateState.Downloading -> {
                    Text("Завантаження ${s.release.versionName}: ${s.percent}%", style = AppType.headline, color = c.label)
                    LinearProgressIndicator(
                        progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth(),
                        color = c.accentFill, trackColor = c.fill, drawStopIndicator = {},
                    )
                }
                is UpdateState.Ready -> {
                    Text("Версія ${s.release.versionName} завантажена", style = AppType.headline, color = c.label)
                    if (!canInstall) Text(
                        "Android попросить один раз дозволити цій апці встановлювати оновлення.",
                        style = AppType.subhead, color = c.secondaryLabel,
                    )
                    CapsuleButton("Встановити", { onInstall(s) }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
