package com.stay.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color as AndroidColor
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stay.R
import com.stay.core.Core
import com.stay.core.Prefs
import com.stay.core.UpdateCenter
import com.stay.core.UpdateCheckResult
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosDynamicTypeSize
import io.github.neoruaa.glasmio.core.IosCardGroupSpacing
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.preference.GlasmioPreferenceEntry
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.scaffold.GlasmioPinnedListPage
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioCard
import io.github.neoruaa.glasmio.ui.GlasmioCardTitle
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBar
import io.github.neoruaa.glasmio.ui.GlasmioSearchBar
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import io.github.neoruaa.glasmio.ui.GlasmioTextField

import org.json.JSONArray
import java.io.File
import java.util.UUID

internal sealed interface GlasmioRoute {
    data object Root : GlasmioRoute
    data class Category(val id: String) : GlasmioRoute
    data class Config(val key: String) : GlasmioRoute
    data object EnabledFeatures : GlasmioRoute
    data object SecretFriends : GlasmioRoute
    data object HideContactsManager : GlasmioRoute
    data object MessageBlockManager : GlasmioRoute
    data object ConversationFolders : GlasmioRoute
    data object CustomAvatars : GlasmioRoute
    data object UpdateSettings : GlasmioRoute
    data object AboutStay : GlasmioRoute
    data object Wallpaper : GlasmioRoute
    data object UpdateHistory : GlasmioRoute
}

@Composable
internal fun GlasmioAppTheme(content: @Composable () -> Unit) {
    GlasmioTheme(dynamicTypeSize = IosDynamicTypeSize.Small) {
        val background = GlasmioTheme.colors.groupedBackground
        GlasmioBackdropHost(
            sampledColor = background,
            modifier = Modifier.fillMaxSize(),
        ) {
            content()
        }
    }
}

@Composable
internal fun GlasmioModuleHome(
    moduleStatus: ModuleStatus,
    uiStyle: UiStyle,
    openFakeLocation: Boolean,
    onOpenFakeLocationHandled: () -> Unit,
    onRestartWeChat: () -> Unit,
    onStyleSelected: (UiStyle) -> Unit,
) {
    val backStack = remember { mutableStateListOf<GlasmioRoute>(GlasmioRoute.Root) }
    val compactProgress = remember { mutableStateOf(0f) }
    var tab by remember { mutableIntStateOf(0) }
    LaunchedEffect(openFakeLocation) {
        if (openFakeLocation) {
            onOpenFakeLocationHandled()
            backStack.add(GlasmioRoute.Config(Prefs.FAKE_LOCATION_ENABLED))
        }
    }
    BackHandler(enabled = backStack.size > 1) { backStack.removeLastOrNull() }
    Box(Modifier.fillMaxSize().background(GlasmioTheme.colors.groupedBackground)) {
        val currentRoute = backStack.lastOrNull() ?: GlasmioRoute.Root
        AnimatedContent(
            targetState = currentRoute,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                (slideInHorizontally { it / 5 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 5 } + fadeOut())
            },
            label = "glasmio-route",
        ) { route ->
            when (route) {
                GlasmioRoute.Root -> when (tab) {
                    0 -> GlasmioHomePage(
                        status = moduleStatus,
                        onRestartWeChat = onRestartWeChat,
                        onOpenRoute = { backStack.add(it) },
                    )
                    1 -> GlasmioFeaturesRoot(
                        onOpenRoute = { backStack.add(it) },
                    )
                    else -> GlasmioAboutPage(
                        status = moduleStatus,
                        uiStyle = uiStyle,
                        onStyleSelected = onStyleSelected,
                        onOpenRoute = { backStack.add(it) },
                    )
                }
                is GlasmioRoute.Category -> GlasmioCategoryPage(
                    categoryId = route.id,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenRoute = { backStack.add(it) },
                )
                is GlasmioRoute.Config -> GlasmioConfigPage(
                    key = route.key,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenRoute = { backStack.add(it) },
                )
                GlasmioRoute.EnabledFeatures -> GlasmioEnabledFeaturesPage(
                    onBack = { backStack.removeLastOrNull() },
                    onOpenRoute = { backStack.add(it) },
                )
                GlasmioRoute.SecretFriends -> GlasmioSecretFriendsPage(
                    onBack = { backStack.removeLastOrNull() },
                    onOpenRoute = { backStack.add(it) },
                )
                GlasmioRoute.HideContactsManager -> GlasmioContactSelectorPage(
                    title = stringResource(R.string.hide_contacts_selector_title),
                    prefsKey = Prefs.HIDDEN_CONTACTS,
                    onBack = { backStack.removeLastOrNull() },
                )
                GlasmioRoute.MessageBlockManager -> GlasmioContactSelectorPage(
                    title = stringResource(R.string.message_block_selector_title),
                    prefsKey = Prefs.MESSAGE_BLOCK_TALKERS,
                    onBack = { backStack.removeLastOrNull() },
                )
                GlasmioRoute.ConversationFolders -> GlasmioConversationFoldersPage(
                    onBack = { backStack.removeLastOrNull() },
                )
                GlasmioRoute.CustomAvatars -> GlasmioCustomAvatarPage(
                    onBack = { backStack.removeLastOrNull() },
                )
                GlasmioRoute.UpdateSettings -> GlasmioUpdateSettingsPage(
                    onBack = { backStack.removeLastOrNull() },
                    onOpenRoute = { backStack.add(it) },
                )
                GlasmioRoute.AboutStay -> GlasmioAboutStayPage(
                    onBack = { backStack.removeLastOrNull() },
                    onOpenRoute = { backStack.add(it) },
                )
                GlasmioRoute.Wallpaper -> GlasmioWallpaperPage(
                    onBack = { backStack.removeLastOrNull() },
                )
                GlasmioRoute.UpdateHistory -> GlasmioUpdateHistoryPage(
                    onBack = { backStack.removeLastOrNull() },
                )
            }
        }
        if (backStack.size == 1) {
            val items = listOf(
                GlasmioTabItem(0, "首页", SfSymbol.House),
                GlasmioTabItem(1, "功能", SfSymbol.Layers),
                GlasmioTabItem(2, "关于", SfSymbol.InfoCircle),
            )
            GlasmioNavigationBar(
                items = items,
                selectedKey = tab,
                onSelected = { tab = it },
                onExpand = {},
                compactProgress = compactProgress,
                compactSize = 56.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 36.dp),
            )
        }
    }
}

@Composable
private fun GlasmioHomePage(
    status: ModuleStatus,
    onRestartWeChat: () -> Unit,
    onOpenRoute: (GlasmioRoute) -> Unit,
) {
    val context = LocalContext.current
    var checking by remember { mutableStateOf(false) }
    GlasmioPinnedListPage(
        title = "Stay",
        subtitle = "WeChat, Beyond the Ordinary",
        bottomPadding = 122.dp,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            GlasmioCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(42.dp).clip(CircleShape)
                                .background(if (status.active) Color(0xFF34C759).copy(alpha = 0.16f) else Color(0xFFFF3B30).copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            SfIcon(
                                if (status.active) "checkmark.circle.fill" else "exclamationmark.triangle.fill",
                                contentDescription = null,
                                size = 22.dp,
                                tint = if (status.active) Color(0xFF34C759) else Color(0xFFFF3B30),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (status.active) stringResource(R.string.status_active) else stringResource(R.string.status_inactive),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (status.active) stringResource(R.string.home_status_running) else stringResource(R.string.home_status_inactive),
                                fontSize = 12.sp,
                                color = GlasmioTheme.colors.secondaryContent,
                            )
                        }
                    }
                    if (UpdateCenter.hasUpdate) {
                        GlasmioButton(
                            onClick = { onOpenRoute(GlasmioRoute.UpdateSettings) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.update_new_version_pill)) }
                    }
                }
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.home_section_actions)) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlasmioHomeActionTile(
                        title = stringResource(R.string.home_action_join_group),
                        symbol = "person.2.fill",
                        modifier = Modifier.weight(1f),
                        onClick = { UrlOpener.open(context, "https://t.me/QiuYestay") },
                    )
                    GlasmioHomeActionTile(
                        title = stringResource(R.string.home_action_restart_wechat),
                        symbol = "arrow.clockwise",
                        modifier = Modifier.weight(1f),
                        onClick = onRestartWeChat,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlasmioHomeActionTile(
                        title = stringResource(R.string.home_action_repository),
                        symbol = "chevron.left.forwardslash.chevron.right",
                        modifier = Modifier.weight(1f),
                        onClick = { UrlOpener.open(context, "https://github.com/diyiqiuye/Stay") },
                    )
                    GlasmioHomeActionTile(
                        title = if (checking) "检查中…" else stringResource(R.string.home_action_check_update),
                        symbol = "arrow.down.circle",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!checking) {
                                checking = true
                                UpdateCenter.checkManual(context) { result ->
                                    checking = false
                                    val msg = when (result) {
                                        UpdateCheckResult.UPDATE_FOUND -> "发现新版本 ${UpdateCenter.latestRelease?.tag.orEmpty()}"
                                        UpdateCheckResult.UP_TO_DATE -> "已是最新版本"
                                        UpdateCheckResult.FAILED -> "检查失败"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    )
                }
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.home_section_device)) }
        item {
            GlasmioGroupedList {
                GlasmioListRow(
                    title = "手机型号",
                    detail = "${Build.MANUFACTURER} ${Build.MODEL}",
                    leading = { SfIcon("iphone", contentDescription = null, size = 18.dp, tint = GlasmioTheme.colors.accent) },
                    showTopSeparator = false,
                )
                GlasmioListRow(
                    title = stringResource(R.string.home_action_support_dev),
                    subtitle = stringResource(R.string.home_support_dev_summary),
                    leading = { SfIcon("heart.fill", contentDescription = null, size = 18.dp, tint = GlasmioTheme.colors.accent) },
                    onClick = { UrlOpener.open(context, "https://afdian.com/a/QiuYeStay") },
                )
                GlasmioListRow(
                    title = "系统指纹",
                    subtitle = Build.FINGERPRINT,
                    leading = { SfIcon("fingerprint", contentDescription = null, size = 18.dp, tint = GlasmioTheme.colors.accent) },
                )
            }
        }
    }
}

@Composable
private fun GlasmioHomeActionTile(
    title: String,
    symbol: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    GlasmioCard(modifier = modifier, onClick = onClick) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SfIcon(symbol, contentDescription = null, size = 20.dp, tint = GlasmioTheme.colors.accent)
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun GlasmioFeaturesRoot(
    onOpenRoute: (GlasmioRoute) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val specs = remember { allFeatureSpecs() }
    val mainSpecs = remember { mainFeatureSpecs() }
    val enabledMainCount = mainSpecs.count { prefs.getBoolean(it.key, it.default) }
    val states = remember(specs) {
        mutableStateMapOf<String, Boolean>().apply {
            specs.forEach { put(it.key, prefs.getBoolean(it.key, it.default)) }
        }
    }
    fun setFeature(spec: FeatureSpec, checked: Boolean) {
        states[spec.key] = checked
        prefs.edit().putBoolean(spec.key, checked).apply()
    }
    var queryValue by remember { mutableStateOf(TextFieldValue("")) }
    var searchActive by remember { mutableStateOf(false) }
    val query = queryValue.text
    val searching = query.isNotBlank()
    val results = remember(query) { searchFeatureSpecs(query, context) }
    val showSecretEntry = remember(query) {
        val q = query.trim()
        q.isNotEmpty() && ("密友".contains(q, ignoreCase = true) || "隐藏联系人".contains(q, ignoreCase = true) || q.contains("密友") || q.contains("隐藏联系人"))
    }
    val showChatLayoutEntry = remember(query) {
        val q = query.trim()
        q.isNotEmpty() && ("聊天布局".contains(q, ignoreCase = true) || q.contains("布局") || q.contains("边距"))
    }
    GlasmioPinnedListPage(
        title = "功能",
        bottomPadding = 122.dp,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            GlasmioSearchBar(
                query = queryValue,
                onQueryChange = { queryValue = it },
                active = searchActive,
                onActiveChange = { searchActive = it },
                onClose = {
                    searchActive = false
                    queryValue = TextFieldValue("")
                },
                placeholder = stringResource(R.string.feature_search_hint),
                closeContentDescription = "清除搜索",
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (!searching) {
            item {
                GlasmioGroupedList {
                    GlasmioListRow(
                        title = stringResource(R.string.feature_enabled_title),
                        detail = "$enabledMainCount/${mainSpecs.size}",
                        trailing = {
                            GlasmioEnabledProgressRing(
                                enabled = enabledMainCount,
                                total = mainSpecs.size,
                            )
                        },
                        showTopSeparator = false,
                        onClick = { onOpenRoute(GlasmioRoute.EnabledFeatures) },
                    )
                }
            }
        }
        if (searching) {
            if (results.isEmpty() && !showSecretEntry && !showChatLayoutEntry) {
                item {
                    Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.feature_search_empty), color = GlasmioTheme.colors.secondaryContent)
                    }
                }
            } else {
                if (showChatLayoutEntry) {
                    item {
                        GlasmioGroupedList {
                            GlasmioListRow(
                                title = stringResource(R.string.chat_layout_title),
                                showTopSeparator = false,
                                onClick = { onOpenRoute(GlasmioRoute.Config("chat_layout")) },
                            )
                        }
                    }
                }
                if (showSecretEntry) {
                    item {
                        GlasmioGroupedList {
                            GlasmioListRow(
                                title = stringResource(R.string.feature_hide_contacts),
                                subtitle = stringResource(R.string.feature_hide_contacts_entry_summary),
                                leading = { SfIcon("eye.slash.fill", contentDescription = null, size = 20.dp, tint = GlasmioTheme.colors.accent) },
                                showTopSeparator = false,
                                onClick = { onOpenRoute(GlasmioRoute.SecretFriends) },
                            )
                        }
                    }
                }
                if (results.isNotEmpty()) {
                    item {
                        GlasmioGroupedList {
                            results.forEachIndexed { index, (spec, category) ->
                                val needsConfig = featureNeedsConfig(spec.key)
                                val isAction = spec.key == Prefs.HIDE_CONTACTS_MANAGE
                                GlasmioFeatureRow(
                                    spec = spec,
                                    checked = states[spec.key] ?: spec.default,
                                    showTopSeparator = index != 0,
                                    onCheckedChange = { setFeature(spec, it) },
                                    onOpenConfig = when {
                                        isAction -> {
                                            { onOpenRoute(GlasmioRoute.HideContactsManager) }
                                        }
                                        needsConfig -> {
                                            {
                                                when (spec.key) {
                                                    Prefs.HIDE_CONTACTS_ENABLED -> onOpenRoute(GlasmioRoute.SecretFriends)
                                                    Prefs.CONVERSATION_AGGREGATION_ENABLED,
                                                    Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED,
                                                    -> onOpenRoute(GlasmioRoute.ConversationFolders)
                                                    Prefs.CUSTOM_AVATAR_ENABLED -> onOpenRoute(GlasmioRoute.CustomAvatars)
                                                    Prefs.MESSAGE_BLOCK_ENABLED -> onOpenRoute(GlasmioRoute.MessageBlockManager)
                                                    else -> onOpenRoute(GlasmioRoute.Config(spec.key))
                                                }
                                            }
                                        }
                                        else -> null
                                    },
                                    isAction = isAction,
                                    subtitleOverride = if (searching) stringResource(category.titleRes) else null,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            item {
                GlasmioGroupedList {
                    featureCategories().forEachIndexed { index, category ->
                        GlasmioListRow(
                            title = stringResource(category.titleRes),
                            leading = {
                                Icon(
                                    imageVector = category.icon,
                                    contentDescription = null,
                                    tint = GlasmioTheme.colors.accent,
                                    modifier = Modifier.size(22.dp),
                                )
                            },
                            showTopSeparator = index != 0,
                            onClick = { onOpenRoute(GlasmioRoute.Category(category.id)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlasmioCategoryPage(
    categoryId: String,
    onBack: () -> Unit,
    onOpenRoute: (GlasmioRoute) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val category = remember(categoryId) { featureCategories().firstOrNull { it.id == categoryId } }
    val specs = remember(category) { category?.features.orEmpty() }
    val states = remember(specs) {
        mutableStateMapOf<String, Boolean>().apply {
            specs.forEach { put(it.key, prefs.getBoolean(it.key, it.default)) }
        }
    }
    fun setFeature(spec: FeatureSpec, checked: Boolean) {
        states[spec.key] = checked
        prefs.edit().putBoolean(spec.key, checked).apply()
    }
    GlasmioPinnedListPage(
        title = category?.let { stringResource(it.titleRes) } ?: "",
        onNavigateBack = onBack,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (category == null) {
            item { Text(stringResource(R.string.feature_category_empty), modifier = Modifier.padding(16.dp)) }
        } else {
            if (specs.isNotEmpty()) {
                item {
                    GlasmioGroupedList {
                        specs.forEachIndexed { index, spec ->
                            val needsConfig = featureNeedsConfig(spec.key)
                            GlasmioFeatureRow(
                                spec = spec,
                                checked = states[spec.key] ?: spec.default,
                                showTopSeparator = index != 0,
                                onCheckedChange = { setFeature(spec, it) },
                                onOpenConfig = when {
                                    spec.key == Prefs.HIDE_CONTACTS_MANAGE -> {
                                        { onOpenRoute(GlasmioRoute.HideContactsManager) }
                                    }
                                    needsConfig -> {
                                        {
                                            when (spec.key) {
                                                Prefs.CONVERSATION_AGGREGATION_ENABLED -> onOpenRoute(GlasmioRoute.ConversationFolders)
                                                Prefs.CUSTOM_AVATAR_ENABLED -> onOpenRoute(GlasmioRoute.CustomAvatars)
                                                Prefs.MESSAGE_BLOCK_ENABLED -> onOpenRoute(GlasmioRoute.MessageBlockManager)
                                                Prefs.HIDE_CONTACTS_ENABLED -> onOpenRoute(GlasmioRoute.SecretFriends)
                                                else -> onOpenRoute(GlasmioRoute.Config(spec.key))
                                            }
                                        }
                                    }
                                    else -> null
                                },
                            )
                        }
                    }
                }
            }
            if (category.id == CATEGORY_CHAT) {
                item {
                    GlasmioGroupedList {
                        GlasmioListRow(
                            title = stringResource(R.string.chat_layout_title),
                            leading = { SfIcon("rectangle.3.group", contentDescription = null, size = 20.dp, tint = GlasmioTheme.colors.accent) },
                            showTopSeparator = false,
                            onClick = { onOpenRoute(GlasmioRoute.Config("chat_layout")) },
                        )
                    }
                }
            }
            if (category.id == CATEGORY_BEAUTIFY) {
                item {
                    GlasmioGroupedList {
                        GlasmioListRow(
                            title = stringResource(R.string.wallpaper_title),
                            subtitle = stringResource(R.string.wallpaper_desc),
                            leading = { SfIcon("photo.on.rectangle", contentDescription = null, size = 20.dp, tint = GlasmioTheme.colors.accent) },
                            showTopSeparator = false,
                            onClick = { onOpenRoute(GlasmioRoute.Wallpaper) },
                        )
                    }
                }
            }
            if (category.hasSecretFriendsEntry) {
                item {
                    GlasmioGroupedList {
                        GlasmioListRow(
                            title = stringResource(R.string.feature_hide_contacts),
                            subtitle = stringResource(R.string.feature_hide_contacts_entry_summary),
                            leading = { SfIcon("eye.slash.fill", contentDescription = null, size = 20.dp, tint = GlasmioTheme.colors.accent) },
                            showTopSeparator = false,
                            onClick = { onOpenRoute(GlasmioRoute.SecretFriends) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun GlasmioFeatureRow(
    spec: FeatureSpec,
    checked: Boolean,
    showTopSeparator: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpenConfig: (() -> Unit)? = null,
    isAction: Boolean = false,
    subtitleOverride: String? = null,
) {
    val title = stringResource(spec.titleRes)
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val selectorCountText = when (spec.key) {
        Prefs.HIDE_CONTACTS_MANAGE -> stringResource(
            R.string.selector_selected_count,
            prefs.getStringSet(Prefs.HIDDEN_CONTACTS, emptySet())?.size ?: 0,
        )
        Prefs.MESSAGE_BLOCK_ENABLED -> stringResource(
            R.string.selector_selected_count,
            prefs.getStringSet(Prefs.MESSAGE_BLOCK_TALKERS, emptySet())?.size ?: 0,
        )
        Prefs.CUSTOM_AVATAR_ENABLED -> stringResource(
            R.string.selector_avatar_set_count,
            uiReadAvatarMap(prefs).size,
        )
        else -> null
    }
    val baseDescription = subtitleOverride ?: stringResource(featureDescriptionRes(spec))
    val description = if (selectorCountText == null) baseDescription else "$baseDescription · $selectorCountText"
    val colors = GlasmioTheme.colors
    val icon: @Composable () -> Unit = {
        Icon(
            imageVector = spec.icon,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(21.dp),
        )
    }
    if (isAction) {
        GlasmioPreferenceEntry(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            description = description,
            icon = icon,
            trailingContent = { SfIcon("chevron.right", contentDescription = null, size = 14.dp, tint = colors.secondaryContent) },
            onClick = onOpenConfig,
            showTopSeparator = showTopSeparator,
        )
    } else if (onOpenConfig != null) {
        GlasmioPreferenceEntry(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            description = description,
            icon = icon,
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SfIcon("chevron.right", contentDescription = null, size = 13.dp, tint = colors.secondaryContent)
                    Spacer(Modifier.width(6.dp))
                    GlasmioSwitch(checked = checked, onCheckedChange = onCheckedChange)
                }
            },
            onClick = onOpenConfig,
            showTopSeparator = showTopSeparator,
        )
    } else {
        GlasmioPreferenceEntry(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            description = description,
            icon = icon,
            trailingContent = { GlasmioSwitch(checked = checked, onCheckedChange = onCheckedChange) },
            onClick = { onCheckedChange(!checked) },
            showTopSeparator = showTopSeparator,
        )
    }
}

@Composable
private fun GlasmioEnabledProgressRing(enabled: Int, total: Int) {
    val progress = if (total > 0) (enabled.toFloat() / total).coerceIn(0f, 1f) else 0f
    val accent = Color(0xFF34C759)
    val track = GlasmioTheme.colors.secondaryContent.copy(alpha = 0.22f)
    Canvas(Modifier.size(22.dp)) {
        val strokeWidth = 2.5.dp.toPx()
        val inset = strokeWidth / 2f
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        val topLeft = Offset(inset, inset)
        drawArc(
            color = track,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
        if (progress > 0f) {
            drawArc(
                color = accent,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
private fun GlasmioEnabledFeaturesPage(
    onBack: () -> Unit,
    onOpenRoute: (GlasmioRoute) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val specs = remember { mainFeatureSpecs() }
    val states = remember(specs) {
        mutableStateMapOf<String, Boolean>().apply {
            specs.forEach { put(it.key, prefs.getBoolean(it.key, it.default)) }
        }
    }
    fun setFeature(spec: FeatureSpec, checked: Boolean) {
        states[spec.key] = checked
        prefs.edit().putBoolean(spec.key, checked).apply()
    }
    val enabled = specs.filter { states[it.key] == true }
    GlasmioPinnedListPage(
        title = stringResource(R.string.feature_enabled_title),
        onNavigateBack = onBack,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (enabled.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.feature_enabled_empty), color = GlasmioTheme.colors.secondaryContent)
                }
            }
        } else {
            item {
                GlasmioGroupedList {
                    enabled.forEachIndexed { index, spec ->
                        val needsConfig = featureNeedsConfig(spec.key)
                        GlasmioFeatureRow(
                            spec = spec,
                            checked = states[spec.key] ?: spec.default,
                            showTopSeparator = index != 0,
                            onCheckedChange = { setFeature(spec, it) },
                            onOpenConfig = when {
                                spec.key == Prefs.HIDE_CONTACTS_MANAGE -> {
                                    { onOpenRoute(GlasmioRoute.HideContactsManager) }
                                }
                                needsConfig -> {
                                    {
                                        when (spec.key) {
                                            Prefs.CONVERSATION_AGGREGATION_ENABLED,
                                            Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED,
                                            -> onOpenRoute(GlasmioRoute.ConversationFolders)
                                            Prefs.CUSTOM_AVATAR_ENABLED -> onOpenRoute(GlasmioRoute.CustomAvatars)
                                            Prefs.MESSAGE_BLOCK_ENABLED -> onOpenRoute(GlasmioRoute.MessageBlockManager)
                                            Prefs.HIDE_CONTACTS_ENABLED -> onOpenRoute(GlasmioRoute.SecretFriends)
                                            else -> onOpenRoute(GlasmioRoute.Config(spec.key))
                                        }
                                    }
                                }
                                else -> null
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlasmioSecretFriendsPage(
    onBack: () -> Unit,
    onOpenRoute: (GlasmioRoute) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val specs = remember { secretFriendsFeatures() }
    val states = remember(specs) {
        mutableStateMapOf<String, Boolean>().apply {
            specs.forEach { put(it.key, prefs.getBoolean(it.key, it.default)) }
        }
    }
    fun setFeature(spec: FeatureSpec, checked: Boolean) {
        states[spec.key] = checked
        prefs.edit().putBoolean(spec.key, checked).apply()
    }
    GlasmioPinnedListPage(
        title = stringResource(R.string.feature_hide_contacts),
        onNavigateBack = onBack,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            GlasmioGroupedList {
                specs.forEachIndexed { index, spec ->
                    val isManage = spec.key == Prefs.HIDE_CONTACTS_MANAGE
                    GlasmioFeatureRow(
                        spec = spec,
                        checked = states[spec.key] ?: spec.default,
                        showTopSeparator = index != 0,
                        onCheckedChange = { setFeature(spec, it) },
                        onOpenConfig = if (isManage) {
                            { onOpenRoute(GlasmioRoute.HideContactsManager) }
                        } else null,
                        isAction = isManage,
                    )
                }
            }
        }
    }
}

