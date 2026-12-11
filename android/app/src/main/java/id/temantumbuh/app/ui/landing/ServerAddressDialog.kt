package id.temantumbuh.app.ui.landing

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import id.temantumbuh.app.BuildConfig
import id.temantumbuh.app.R
import id.temantumbuh.app.data.prefs.ServerAddress
import id.temantumbuh.app.ui.components.TtConfirmDialog
import id.temantumbuh.app.ui.components.TtTextButton
import id.temantumbuh.app.ui.components.TtTextField
import id.temantumbuh.app.ui.theme.TtTheme

/**
 * Sets the backend address on the device (long-press the logo on the landing screen). Saving restarts the
 * app so every client is rebuilt with the new address. See [ServerAddress].
 */
@Composable
fun ServerAddressDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val saved = remember { ServerAddress.read(context) }
    var text by remember { mutableStateOf(saved ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    val invalid = stringResource(R.string.server_address_invalid)
    TtConfirmDialog(
        title = stringResource(R.string.server_address_title),
        body = stringResource(R.string.server_address_body, saved ?: BuildConfig.API_BASE_URL),
        confirmLabel = stringResource(R.string.server_address_save),
        onConfirm = {
            val url = ServerAddress.normalize(text)
            if (url == null) {
                error = invalid
            } else {
                ServerAddress.save(context, url)
                restartApp(context)
            }
        },
        onDismiss = onDismiss,
    ) {
        TtTextField(
            value = text,
            onValueChange = { text = it; error = null },
            label = stringResource(R.string.server_address_label),
            helper = stringResource(R.string.server_address_helper),
            error = error,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Done,
            autoCorrect = false,
            modifier = Modifier.fillMaxWidth(),
        )
        if (saved != null) {
            TtTextButton(stringResource(R.string.server_address_reset), onClick = {
                ServerAddress.save(context, null)
                restartApp(context)
            })
        }
        Text(
            stringResource(R.string.server_address_note),
            style = MaterialTheme.typography.bodySmall,
            color = TtTheme.colors.mutedText,
        )
    }
}

/** Relaunches the app in a new process so AppContainer reads the new address. */
private fun restartApp(context: Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    context.startActivity(intent)
    Runtime.getRuntime().exit(0)
}
