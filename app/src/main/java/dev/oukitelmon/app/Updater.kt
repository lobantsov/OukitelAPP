package dev.oukitelmon.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import dev.oukitelmon.protocol.AppRelease
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface UpdateState {
    data object None : UpdateState
    data class Available(val release: AppRelease, val error: String? = null) : UpdateState
    data class Downloading(val release: AppRelease, val percent: Int) : UpdateState
    /** Downloaded and checked; the system installer asks the user to confirm. */
    data class Ready(val release: AppRelease, val apk: File) : UpdateState
}

/** Offers new versions published as GitHub releases of [BuildConfig.UPDATE_REPO]. */
class Updater(private val app: Context, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.None)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val dir = File(app.cacheDir, "updates")
    private val prefs = app.getSharedPreferences("updater", Context.MODE_PRIVATE)
    private var lastCheckMs: Long? = null

    /** Checks for as long as the process lives, which with background monitoring is all day. */
    fun start() {
        scope.launch {
            withContext(Dispatchers.IO) { dir.deleteRecursively() }
            while (isActive) {
                checkIfDue(0)
                delay(CHECK_EVERY_MS)
            }
        }
    }

    /** Called when the screen opens, because timers can be late while the phone sleeps. */
    fun onScreenOpened() {
        scope.launch { checkIfDue(RECHECK_ON_OPEN_MS) }
    }

    private suspend fun checkIfDue(minAgeMs: Long) {
        val now = SystemClock.elapsedRealtime()
        if (lastCheckMs?.let { now - it < minAgeMs } == true) return
        if (_state.value !is UpdateState.None && _state.value !is UpdateState.Available) return
        lastCheckMs = now
        val release = try {
            withContext(Dispatchers.IO) { fetchLatest() }
        } catch (e: IOException) {
            lastCheckMs = null // offline: try again the next time the screen opens
            null
        }
        if (release == null || release.versionCode <= BuildConfig.VERSION_CODE) return
        // a download may have started while the check was running
        if (_state.value is UpdateState.None || _state.value is UpdateState.Available) {
            _state.value = UpdateState.Available(release)
            notifyOnce(release)
        }
    }

    fun download() {
        val release = (_state.value as? UpdateState.Available)?.release ?: return
        _state.value = UpdateState.Downloading(release, 0)
        scope.launch {
            _state.value = try {
                val apk = withContext(Dispatchers.IO) { fetchApk(release) }
                UpdateState.Ready(release, apk)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UpdateState.Available(release, "Не вдалося завантажити: ${e.message}")
            }
        }
    }

    /** Whether the user has allowed this app to install APKs (a one-time Android setting). */
    fun canInstall(): Boolean = app.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent() =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))

    fun installIntent(apk: File): Intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(FileProvider.getUriForFile(app, "${app.packageName}.updates", apk), "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    private fun fetchLatest(): AppRelease? {
        val c = open("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
        c.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            // 404: nothing published yet
            if (c.responseCode != HttpURLConnection.HTTP_OK) return null
            return AppRelease.parse(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }

    private fun fetchApk(release: AppRelease): File {
        dir.deleteRecursively()
        dir.mkdirs()
        val file = File(dir, "update-${release.versionCode}.apk")
        val hash = MessageDigest.getInstance("SHA-256")
        var done = 0L
        val c = open(release.apkUrl)
        try {
            if (c.responseCode != HttpURLConnection.HTTP_OK) throw IOException("GitHub відповів ${c.responseCode}")
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        hash.update(buf, 0, n)
                        done += n
                        val percent = if (release.size > 0) (done * 100 / release.size).toInt().coerceAtMost(100) else 0
                        _state.value = UpdateState.Downloading(release, percent)
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        val sha = hash.digest().joinToString("") { "%02x".format(it) }
        if (done != release.size || (release.sha256 != null && release.sha256 != sha)) {
            file.delete()
            throw IOException("файл пошкоджено, спробуй ще раз")
        }
        return file
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "OukitelMonitor")
    }

    /** One notification per version, so a postponed update does not nag. */
    private fun notifyOnce(release: AppRelease) {
        if (prefs.getInt(KEY_NOTIFIED, 0) >= release.versionCode) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        app.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Оновлення апки", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        NotificationManagerCompat.from(app).notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_bolt)
                .setContentTitle("Є нова версія ${release.versionName}")
                .setContentText("Відкрий апку, щоб оновити")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
        prefs.edit().putInt(KEY_NOTIFIED, release.versionCode).apply()
    }

    private companion object {
        const val CHECK_EVERY_MS = 6 * 60 * 60_000L
        const val RECHECK_ON_OPEN_MS = 15 * 60_000L
        const val CHANNEL = "updates"
        const val NOTIFICATION_ID = 2
        const val KEY_NOTIFIED = "notified_version"
    }
}
