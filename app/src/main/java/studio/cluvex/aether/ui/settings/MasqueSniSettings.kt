package studio.cluvex.aether.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import studio.cluvex.aether.R
import studio.cluvex.aether.ai.AiTopic
import studio.cluvex.aether.core.MasqueSniRotation
import studio.cluvex.aether.model.ConnectionProfile
import studio.cluvex.aether.model.MasqueSniList
import studio.cluvex.aether.ui.components.LtrOutlinedTextField

/**
 * 1.8.0 (ticket #151): Settings -> Connection -> "MASQUE server name (SNI)".
 *
 * One name per line. Blank lines, duplicates and entries that are not a host
 * name are ignored when the list is used (and the invalid ones are named under
 * the field); an empty list means the built-in defaults. The list is part of the
 * saved profile, so it survives a restart and every reconnect.
 */
fun LazyListScope.masqueSniSection(
    profile: ConnectionProfile,
    editable: Boolean,
    onProfileChange: (ConnectionProfile) -> Unit,
) {
    settingsSection {
        GroupCaption(stringResource(R.string.sni_list_caption), aiTopic = AiTopic.MASQUE_SNI_LIST)
        SettingsGroup {
            MasqueSniListBlock(profile, editable, onProfileChange)
        }
        GroupFooter(stringResource(R.string.sni_list_footer))
    }
}

@Composable
private fun MasqueSniListBlock(
    profile: ConnectionProfile,
    editable: Boolean,
    onProfileChange: (ConnectionProfile) -> Unit,
) {
    val context = LocalContext.current
    var replaceKey by remember { mutableIntStateOf(0) }
    val status by MasqueSniRotation.status.collectAsState()
    val stored = remember { MasqueSniRotation.rememberedHere(context) }
    val verified = status.verified ?: stored
    val invalid = MasqueSniList.invalidEntries(profile.masqueSniList)
    val valid = MasqueSniList.parse(profile.masqueSniList)

    SettingsBlock(title = stringResource(R.string.sni_list_label), aiTopic = AiTopic.MASQUE_SNI_LIST) {
        LtrOutlinedTextField(
            value = profile.masqueSniList,
            onValueChange = { onProfileChange(profile.copy(masqueSniList = it)) },
            enabled = editable,
            singleLine = false,
            isError = invalid.isNotEmpty(),
            placeholder = { Text(MasqueSniList.DEFAULT_TEXT) },
            supportingText = {
                Text(
                    if (invalid.isNotEmpty()) {
                        stringResource(R.string.sni_list_invalid, invalid.take(3).joinToString(", "))
                    } else if (valid.isEmpty()) {
                        stringResource(R.string.sni_list_empty_uses_default)
                    } else {
                        stringResource(R.string.sni_list_help, valid.size)
                    },
                )
            },
            replaceKey = replaceKey,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            TextButton(
                enabled = editable,
                onClick = {
                    onProfileChange(
                        profile.copy(masqueSniList = MasqueSniList.merge(profile.masqueSniList, MasqueSniList.SUGGESTED)),
                    )
                    replaceKey++
                },
            ) { Text(stringResource(R.string.sni_list_add_suggested)) }
            TextButton(
                enabled = editable,
                onClick = {
                    onProfileChange(profile.copy(masqueSniList = MasqueSniList.DEFAULT_TEXT))
                    replaceKey++
                },
            ) { Text(stringResource(R.string.sni_list_restore_default)) }
        }
        Text(
            text = if (verified != null) {
                stringResource(R.string.sni_list_verified, verified)
            } else {
                stringResource(R.string.sni_list_not_verified)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (status.blocked.isNotEmpty()) {
            Text(
                text = stringResource(R.string.sni_list_blocked, status.blocked.take(5).joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
