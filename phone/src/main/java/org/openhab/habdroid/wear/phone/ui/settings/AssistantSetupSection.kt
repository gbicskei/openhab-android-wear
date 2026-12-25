package org.openhab.habdroid.wear.phone.ui.settings

import org.openhab.habdroid.wear.phone.util.asString
import org.openhab.habdroid.wear.phone.R
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val SETUP_DOC_URL =
    "https://github.com/gbicskei/openhab-android-wear/blob/master/docs/voice-assistant-setup.md"

private const val GRANT_COMMAND =
    "adb shell pm grant org.openhab.habdroid.wear android.permission.WRITE_SECURE_SETTINGS"

@Composable
fun AssistantSetupSection(
    viewModel: AssistantSetupViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { viewModel.test() }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.assist_title),
            style = MaterialTheme.typography.titleMedium
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.assist_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        // ─── Check status ───
        OutlinedButton(
            onClick = viewModel::test,
            enabled = !state.isTesting
        ) {
            if (state.isTesting) {
                CircularProgressIndicator(
                    modifier = Modifier.height(16.dp).width(16.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(stringResource(R.string.assist_check), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }

        state.testResult?.let { result ->
            Text(
                text = when {
                    result.hasPermission && result.isRegistered -> stringResource(R.string.assist_ok)
                    result.hasPermission && !result.isRegistered -> stringResource(R.string.assist_not_registered)
                    else -> stringResource(R.string.assist_setup_needed)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (result.hasPermission && result.isRegistered)
                    MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        if (state.testResult?.let { it.hasPermission && !it.isRegistered } == true) {
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = viewModel::register, enabled = !state.isRegistering) { Text(stringResource(R.string.assist_register), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        state.statusMessage?.let { msg ->
            Text(
                text = msg.asString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(16.dp))

        // ─── Setup link ───
        Text(
            text = stringResource(R.string.assist_one_time),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = GRANT_COMMAND,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
        )
        OutlinedButton(onClick = {
            scope.launch {
                clipboard.setClipEntry(
                    ClipEntry(android.content.ClipData.newPlainText("adb command", GRANT_COMMAND))
                )
            }
        }) {
            Text(stringResource(R.string.assist_copy_command), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = stringResource(R.string.assist_instructions),
            style = MaterialTheme.typography.bodyMedium.copy(
                textDecoration = TextDecoration.Underline
            ),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SETUP_DOC_URL)))
            }
        )
    }
}
