package com.nooralhakami.docreader.ui.update

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nooralhakami.docreader.BuildConfig
import com.nooralhakami.docreader.R
import com.nooralhakami.docreader.core.update.ForcedUpdateReason
import com.nooralhakami.docreader.core.update.UpdateDecision
import com.nooralhakami.docreader.core.update.UpdateManifest
import com.nooralhakami.docreader.core.update.UpdateManifestParser
import com.nooralhakami.docreader.core.update.UpdatePolicyEvaluator
import com.nooralhakami.docreader.data.ReaderPreferences
import com.nooralhakami.docreader.ui.components.copyTextToClipboard
import com.nooralhakami.docreader.ui.theme.LocalReaderPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val DEFAULT_DOWNLOAD_PAGE_URL = "https://nooralhakami.github.io/doc-reader-android/"

/**
 * Privacy-first Updates & About bottom sheet.
 *
 * The default APK holds NO `INTERNET` permission. Update checks are OFF by default.
 * When the user explicitly opts in, they can either open the official download page
 * in their browser (`ACTION_VIEW`) or inspect a downloaded `update.json` file via SAF.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatesBottomSheet(
    prefs: ReaderPreferences,
    onUpdatePrefs: ((ReaderPreferences) -> ReaderPreferences) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalReaderPalette.current
    val scope = rememberCoroutineScope()

    var statusText by remember { mutableStateOf<String?>(null) }
    var optionalManifest by remember { mutableStateOf<UpdateManifest?>(null) }
    var forcedDecision by remember { mutableStateOf<UpdateDecision.ForcedUpdate?>(null) }

    val openJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                        it.readText()
                    }
                } catch (_: Exception) {
                    null
                }
            }
            if (raw.isNullOrBlank()) {
                statusText = context.getString(R.string.updates_invalid_json)
                return@launch
            }
            val parsed = UpdateManifestParser.parse(raw).getOrElse {
                statusText = context.getString(R.string.updates_invalid_json)
                return@launch
            }
            val decision = UpdatePolicyEvaluator.evaluate(
                currentVersion = BuildConfig.VERSION_NAME.substringBefore('-'),
                currentVersionCode = BuildConfig.VERSION_CODE,
                manifest = parsed,
                optInEnabled = prefs.updateCheckOptIn,
            )
            when (decision) {
                is UpdateDecision.DisabledByPrivacyDefault -> {
                    statusText = context.getString(R.string.updates_disabled_hint)
                }
                is UpdateDecision.UpToDate -> {
                    statusText = context.getString(R.string.updates_up_to_date, decision.currentVersion)
                }
                is UpdateDecision.OptionalUpdate -> {
                    statusText = null
                    optionalManifest = decision.manifest
                }
                is UpdateDecision.ForcedUpdate -> {
                    statusText = null
                    forcedDecision = decision
                }
            }
        }
    }

    fun openInBrowser(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(context, context.getString(R.string.updates_no_browser), Toast.LENGTH_SHORT).show()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.updates_and_about),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.installed_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.accent,
            )

            Surface(
                color = palette.surfaceVariant,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.updates_privacy_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onBackground,
                    modifier = Modifier.padding(14.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.updates_opt_in_toggle),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = prefs.updateCheckOptIn,
                    onCheckedChange = { enabled ->
                        onUpdatePrefs { it.copy(updateCheckOptIn = enabled) }
                        if (!enabled) statusText = null
                    },
                )
            }

            HorizontalDivider(color = palette.divider)

            if (!prefs.updateCheckOptIn) {
                Text(
                    text = stringResource(R.string.updates_disabled_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurfaceVariant,
                )
            } else {
                Button(
                    onClick = { openInBrowser(DEFAULT_DOWNLOAD_PAGE_URL) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.updates_open_site))
                }
                OutlinedButton(
                    onClick = {
                        openJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.updates_check_local_json))
                }
            }

            if (!statusText.isNullOrBlank()) {
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = statusText.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onBackground,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }

    optionalManifest?.let { manifest ->
        OptionalUpdateDialog(
            manifest = manifest,
            onDownload = { openInBrowser(manifest.downloadUrl.ifBlank { manifest.downloadPageUrl }) },
            onDismiss = { optionalManifest = null },
        )
    }

    forcedDecision?.let { forced ->
        ForcedUpdateDialog(
            manifest = forced.manifest,
            reason = forced.reason,
            onDownload = { openInBrowser(forced.manifest.downloadUrl.ifBlank { forced.manifest.downloadPageUrl }) },
            onClosePreview = { forcedDecision = null },
        )
    }
}

@Composable
fun OptionalUpdateDialog(
    manifest: UpdateManifest,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val notes = localizedNotes(manifest)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.updates_optional_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.updates_new_version, manifest.latestVersion),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (notes.isNotBlank()) {
                    Text(notes, style = MaterialTheme.typography.bodyMedium)
                }
                if (manifest.sha256.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${stringResource(R.string.sha256_label)}:",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(
                        text = manifest.sha256,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    TextButton(
                        onClick = {
                            copyTextToClipboard(context, manifest.sha256)
                            Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.copy))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDownload, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.updates_download_browser))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.updates_later))
            }
        },
    )
}

@Composable
fun ForcedUpdateDialog(
    manifest: UpdateManifest,
    reason: ForcedUpdateReason,
    onDownload: () -> Unit,
    onClosePreview: () -> Unit,
) {
    val context = LocalContext.current
    val notes = localizedNotes(manifest)
    val reasonText = when (reason) {
        ForcedUpdateReason.BELOW_MIN_SUPPORTED ->
            stringResource(R.string.updates_forced_reason_min, manifest.minSupportedVersion)
        ForcedUpdateReason.FORCE_FLAG ->
            stringResource(R.string.updates_forced_reason_flag)
    }
    AlertDialog(
        onDismissRequest = onClosePreview,
        title = {
            Text(
                text = stringResource(R.string.updates_forced_title),
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(reasonText, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = stringResource(R.string.updates_new_version, manifest.latestVersion),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (notes.isNotBlank()) {
                    Text(notes, style = MaterialTheme.typography.bodyMedium)
                }
                if (manifest.sha256.isNotBlank()) {
                    Text(
                        text = "${stringResource(R.string.sha256_label)}: ${manifest.sha256}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    TextButton(
                        onClick = {
                            copyTextToClipboard(context, manifest.sha256)
                            Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.copy))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDownload,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.updates_download_browser))
            }
        },
        dismissButton = {
            TextButton(onClick = onClosePreview, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.close))
            }
        },
    )
}

private fun localizedNotes(manifest: UpdateManifest): String {
    val isArabic = Locale.getDefault().language.startsWith("ar")
    return if (isArabic) {
        manifest.releaseNotesAr.ifBlank { manifest.releaseNotesEn }
    } else {
        manifest.releaseNotesEn.ifBlank { manifest.releaseNotesAr }
    }
}
