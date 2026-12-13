package studio.cluvex.aether.ui.components

import studio.cluvex.aether.ai.AiTopic
import studio.cluvex.aether.ui.ai.AiTopicIcon
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import studio.cluvex.aether.R

/**
 * One installed app the user can pick for split tunneling.
 *
 * [captive] marks a Captive Portal sign-in app (public Wi-Fi login), [network] an
 * Android network-validation component. Both are pinned to the top of the list.
 */
data class AppEntry(
    val packageName: String,
    val label: String,
    val system: Boolean = false,
    val captive: Boolean = false,
    val network: Boolean = false,
)

/**
 * 1.8.0 (#117): the Captive Portal sign-in app. A hotel / airport / cafe Wi-Fi
 * login page opens in it, and it can only reach the portal OUTSIDE the tunnel,
 * so it is pinned to the top of the list whenever it is visible. Apps of other
 * manufacturers are found through the captive-portal intent (see
 * [captivePortalHandlers]), so this list only has to name the AOSP / Google ones.
 */
internal val CAPTIVE_PORTAL_PACKAGES = listOf(
    "com.android.captiveportallogin",
    "com.google.android.captiveportallogin",
)

/**
 * 1.8.0 (#117): Android's network-validation components (NetworkStack runs the
 * captive-portal and internet-validation probes; Tethering is the hotspot module).
 * Listed, pinned after the sign-in app, when "Show system apps" is on - or when one
 * of them is already selected, so a choice can always be undone. Every name is
 * made visible by a `<package>` entry in the manifest's `<queries>`.
 */
internal val NETWORK_VALIDATION_PACKAGES = listOf(
    "com.google.android.networkstack",
    "com.android.networkstack",
    "com.android.networkstack.inprocess",
    "com.google.android.networkstack.tethering",
    "com.android.networkstack.tethering",
)

/**
 * A multi-select dialog listing the device's launchable apps. Used to pick
 * which apps the split-tunnel policy applies to. Apps are loaded off the main
 * thread (PackageManager queries can be slow on devices with many apps).
 */
@Composable
fun AppPickerDialog(
    selected: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
    /** The Wi-Fi sign-in tip only makes sense for the split-tunnel list, not for blocked apps. */
    showCaptiveHint: Boolean = true,
) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    val chosen = remember { mutableStateListOf<String>().apply { addAll(selected) } }
    // Icons are decoded once per dialog and kept small (36 dp); the cache bounds memory
    // on devices with hundreds of packages.
    val iconCache = remember { LruCache<String, ImageBitmap>(ICON_CACHE_SIZE) }

    LaunchedEffect(showSystem) {
        // Everything ticked so far stays visible when the system apps are hidden again.
        val keepVisible = chosen.toList()
        apps = null
        apps = withContext(Dispatchers.IO) { loadLaunchableApps(context, showSystem, keepVisible) }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = stringResource(R.string.apps_dialog_title),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    AiTopicIcon(AiTopic.BLOCKED_APPS)
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.apps_search_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                )

                // 1.8.0 (#117): system apps (Captive Portal, network components, Play
                // services, ...) can be picked too; they are hidden by default to keep the
                // list short.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = showSystem, role = Role.Switch, onValueChange = { showSystem = it })
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.apps_show_system),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = showSystem, onCheckedChange = null)
                }

                val loaded = apps
                if (showCaptiveHint && loaded != null && loaded.any { it.captive }) {
                    Text(
                        text = stringResource(R.string.apps_captive_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 380.dp)
                        .padding(top = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (loaded == null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp))
                            Text(
                                text = stringResource(R.string.apps_loading),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        val filtered = remember(query, loaded) {
                            if (query.isBlank()) loaded
                            else loaded.filter {
                                it.label.contains(query, ignoreCase = true) ||
                                    it.packageName.contains(query, ignoreCase = true)
                            }
                        }
                        LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            items(filtered, key = { it.packageName }) { app ->
                                val isChecked = chosen.contains(app.packageName)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .toggleable(
                                            value = isChecked,
                                            role = Role.Checkbox,
                                            onValueChange = { checked ->
                                                // remove first: a package can never be listed twice
                                                chosen.remove(app.packageName)
                                                if (checked) chosen.add(app.packageName)
                                            },
                                        )
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = null,
                                    )
                                    AppIcon(
                                        packageName = app.packageName,
                                        cache = iconCache,
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                    Column(
                                        modifier = Modifier
                                            .padding(start = 12.dp)
                                            .weight(1f),
                                    ) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = when {
                                                app.captive -> stringResource(R.string.apps_captive_tag, app.packageName)
                                                app.network -> stringResource(R.string.apps_network_tag, app.packageName)
                                                app.system -> stringResource(R.string.apps_system_tag, app.packageName)
                                                else -> app.packageName
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
                    TextButton(onClick = { onConfirm(chosen.distinct()) }) {
                        Text(stringResource(R.string.apps_done))
                    }
                }
            }
        }
    }
}

private const val ICON_CACHE_SIZE = 256
private const val ICON_SIZE_DP = 36

/**
 * 1.8.0 (#117): the app's own icon (system apps included), decoded off the main
 * thread. Falls back to a neutral Android glyph when the package has none or is
 * not visible.
 */
@Composable
private fun AppIcon(packageName: String, cache: LruCache<String, ImageBitmap>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(cache.get(packageName), packageName) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) { loadAppIcon(context, packageName) }
            if (loaded != null) cache.put(packageName, loaded)
            value = loaded
        }
    }
    val bitmap = icon
    if (bitmap != null) {
        Image(bitmap = bitmap, contentDescription = null, modifier = modifier.size(ICON_SIZE_DP.dp))
    } else {
        Icon(
            imageVector = Icons.Rounded.Android,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.size(ICON_SIZE_DP.dp),
        )
    }
}

private fun loadAppIcon(context: Context, packageName: String): ImageBitmap? = runCatching {
    val px = (ICON_SIZE_DP * context.resources.displayMetrics.density).toInt().coerceIn(24, 192)
    context.packageManager.getApplicationIcon(packageName).toBitmap(px, px).asImageBitmap()
}.getOrNull()

/**
 * Packages that handle the system's captive-portal sign-in intent
 * ([ConnectivityManager.ACTION_CAPTIVE_PORTAL_SIGN_IN]). This finds the sign-in app
 * of every manufacturer, whatever its package name; the intent is declared in the
 * manifest's `<queries>`, so the handlers are visible without QUERY_ALL_PACKAGES.
 */
private fun captivePortalHandlers(pm: PackageManager): List<String> = runCatching {
    pm.queryIntentActivities(Intent(ConnectivityManager.ACTION_CAPTIVE_PORTAL_SIGN_IN), PackageManager.MATCH_ALL)
        .mapNotNull { it.activityInfo?.packageName }
}.getOrDefault(emptyList())

/**
 * Lists launchable apps (excluding ourselves), sorted by display label. With
 * [includeSystem] the visible system packages are added (see `<queries>` in the
 * manifest: no QUERY_ALL_PACKAGES). The Captive Portal sign-in app is always listed
 * first when the device has it, followed (with [includeSystem]) by the network
 * components, and a package in [keepVisible] is never hidden, so a choice can always
 * be undone.
 */
private fun loadLaunchableApps(
    context: Context,
    includeSystem: Boolean = false,
    keepVisible: Collection<String> = emptyList(),
): List<AppEntry> {
    val pm = context.packageManager
    val own = context.packageName
    val keep = keepVisible.toHashSet()
    val systemFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
    fun isSystem(info: ApplicationInfo?): Boolean = info != null && (info.flags and systemFlags) != 0
    fun labelOf(info: ApplicationInfo): String =
        runCatching { info.loadLabel(pm).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: info.packageName
    fun entryFor(pkg: String, captive: Boolean = false, network: Boolean = false): AppEntry? = runCatching {
        val info = pm.getApplicationInfo(pkg, 0)
        AppEntry(pkg, labelOf(info), system = isSystem(info), captive = captive, network = network)
    }.getOrNull()

    val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
    val launchable = runCatching {
        pm.queryIntentActivities(intent, 0)
            .mapNotNull { ri ->
                val activity = ri.activityInfo ?: return@mapNotNull null
                val pkg = activity.packageName ?: return@mapNotNull null
                if (pkg == own) return@mapNotNull null
                val label = runCatching { ri.loadLabel(pm).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
                AppEntry(pkg, label, system = isSystem(activity.applicationInfo))
            }
    }.getOrDefault(emptyList())
    val launchablePkgs = launchable.mapTo(HashSet()) { it.packageName }

    val installed = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        .filter { it.packageName != own && it.packageName !in launchablePkgs }
    val others = installed
        .filter { (includeSystem && isSystem(it)) || it.packageName in keep }
        .map { AppEntry(it.packageName, labelOf(it), system = isSystem(it)) }

    val captive = (CAPTIVE_PORTAL_PACKAGES + captivePortalHandlers(pm))
        .filter { it != own }
        .distinct()
        .mapNotNull { entryFor(it, captive = true) }
    val network = NETWORK_VALIDATION_PACKAGES
        .filter { includeSystem || it in keep }
        .mapNotNull { entryFor(it, network = true) }
    val pinned = (captive + network).distinctBy { it.packageName }
    val pinnedPkgs = pinned.mapTo(HashSet()) { it.packageName }

    val all = (launchable + others).distinctBy { it.packageName }
        .filter { it.packageName !in pinnedPkgs }
        .sortedBy { it.label.lowercase() }
    return pinned + all
}
