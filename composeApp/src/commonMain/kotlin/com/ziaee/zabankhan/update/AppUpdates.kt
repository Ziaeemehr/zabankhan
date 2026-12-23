package com.ziaee.zabankhan.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.nowMs
import com.ziaee.zabankhan.resources.*
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal const val RELEASES_URL = "https://github.com/Ziaeemehr/zabankhan/releases"
private const val LATEST_RELEASE_API = "https://api.github.com/repos/Ziaeemehr/zabankhan/releases/latest"

private const val DAY_MS = 86_400_000L

/** Device-only state of the update check; backups leave it out. */
internal interface UpdatePrefs {
    var autoCheck: Boolean
    var lastCheckMs: Long
    var lastNotified: String?
}

/** [assetName] is the file of a release that this device can install; a release without it is not offered. */
internal class UpdateSource(val installedVersion: String, val prefs: UpdatePrefs, val assetName: (version: String) -> String)

/** Null where updates come from elsewhere, such as an app store. */
@Composable internal expect fun rememberUpdateSource(): UpdateSource?

private fun versionParts(version: String): List<Int>? {
    val parts = version.split('.')
    if (parts.size != 3) return null
    return parts.map { it.toIntOrNull()?.takeIf { number -> number >= 0 } ?: return null }
}

internal fun newerRelease(body: String, installedVersion: String, assetName: (version: String) -> String): String? {
    val release = Json.parseToJsonElement(body).jsonObject
    if (release["draft"]?.jsonPrimitive?.booleanOrNull == true ||
        release["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return null
    val version = requireNotNull(release["tag_name"]?.jsonPrimitive?.contentOrNull).removePrefix("v")
    val latest = requireNotNull(versionParts(version))
    val installed = versionParts(installedVersion.substringBefore('-')) ?: return null
    val changed = latest.indices.firstOrNull { latest[it] != installed[it] } ?: return null
    if (latest[changed] < installed[changed]) return null
    val wanted = assetName(version)
    return version.takeIf {
        release["assets"]?.jsonArray.orEmpty().any { asset ->
            val fields = asset.jsonObject
            fields["name"]?.jsonPrimitive?.contentOrNull == wanted &&
                fields["state"]?.jsonPrimitive?.contentOrNull == "uploaded"
        }
    }
}

internal suspend fun checkRelease(http: HttpClient, source: UpdateSource): String? = withTimeout(10_000) {
    val response = http.get(LATEST_RELEASE_API) { header("Accept", "application/vnd.github+json") }
    check(response.status.isSuccess()) { "GitHub release request failed: ${response.status}" }
    newerRelease(response.bodyAsText(), source.installedVersion, source.assetName)
}

@Composable
internal fun UpdateReminder(http: HttpClient, snackbar: SnackbarHostState, show: Boolean) {
    val source = rememberUpdateSource() ?: return
    val prefs = source.prefs
    val uri = LocalUriHandler.current
    val action = stringResource(Res.string.update_open_release)
    val message = stringResource(Res.string.update_available)
    LaunchedEffect(http, show) {
        val now = nowMs()
        val last = prefs.lastCheckMs
        if (!show || !prefs.autoCheck || (last <= now && now - last < DAY_MS)) return@LaunchedEffect
        prefs.lastCheckMs = now
        val version = try {
            checkRelease(http, source)
        } catch (_: TimeoutCancellationException) {
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return@LaunchedEffect
        if (version == prefs.lastNotified) return@LaunchedEffect
        // It stays until answered: a dialog of the start screen may cover it. Leaving the screen first means asking another day.
        val answer = snackbar.showSnackbar(message, action, withDismissAction = true, duration = SnackbarDuration.Indefinite)
        prefs.lastNotified = version
        if (answer == SnackbarResult.ActionPerformed) {
            runCatching { uri.openUri("$RELEASES_URL/tag/v$version") }
        }
    }
}

@Composable
internal fun UpdateSettings(http: HttpClient) {
    val source = rememberUpdateSource() ?: return
    val prefs = source.prefs
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    var enabled by remember(prefs) { mutableStateOf(prefs.autoCheck) }
    var checking by remember { mutableStateOf(false) }
    var available by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<StringResource?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().toggleable(value = enabled, role = Role.Switch, onValueChange = { value ->
                enabled = value
                prefs.autoCheck = value
            }),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(Res.string.update_auto_check), Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = null)
        }
        OutlinedButton(enabled = !checking, onClick = {
            checking = true
            available = null
            status = null
            scope.launch {
                try {
                    available = checkRelease(http, source)
                    if (available == null) status = Res.string.update_up_to_date
                } catch (_: TimeoutCancellationException) {
                    status = Res.string.update_check_failed
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    status = Res.string.update_check_failed
                } finally {
                    checking = false
                }
            }
        }) {
            Text(stringResource(if (checking) Res.string.update_checking else Res.string.update_check))
        }
        status?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
        available?.let { version ->
            Text(stringResource(Res.string.update_version_available, version))
            TextButton(onClick = {
                runCatching { uri.openUri("$RELEASES_URL/tag/v$version") }
            }) { Text(stringResource(Res.string.update_open_release)) }
        }
    }
}
