package com.stay.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as M3Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.Dialog
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.layout.Scaffold
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiShape
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.textfield.TextField as CouiTextField
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.TopAppBar
import com.itos.coui.topappbar.TopAppBarButton
import com.stay.R
import com.stay.core.Core
import com.stay.core.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.UUID

@Composable
internal fun CouiModuleHome(
    moduleStatus: ModuleStatus,
    uiStyle: UiStyle,
    onRestartWeChat: () -> Unit,
    onStyleSelected: (UiStyle) -> Unit,
) {
    val homeLabel = stringResource(R.string.tab_home)
    val featuresLabel = stringResource(R.string.tab_features)
    val aboutLabel = stringResource(R.string.tab_about)
    val homeIcon = CouiIcons.Filled.Grid
    val featuresIcon = CouiIcons.Outlined.Setting
    val featuresSelectedIcon = CouiIcons.Filled.Setting
    val aboutIcon = CouiIcons.Outlined.Info
    val aboutSelectedIcon = CouiIcons.Filled.Info
    val navigationItems = remember(
        homeLabel,
        featuresLabel,
        aboutLabel,
        homeIcon,
        featuresIcon,
        featuresSelectedIcon,
        aboutIcon,
        aboutSelectedIcon,
    ) {
        listOf(
            CouiNavigationItem(homeLabel, homeIcon),
            CouiNavigationItem(
                featuresLabel,
                featuresIcon,
                featuresSelectedIcon,
            ),
            CouiNavigationItem(
                aboutLabel,
                aboutIcon,
                aboutSelectedIcon,
            ),
        )
    }
    val pagerState = rememberPagerState(pageCount = { navigationItems.size })
    val scope = rememberCoroutineScope()
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors(dark)

    var restartTick by remember { mutableIntStateOf(0) }
    val restartRotation by animateFloatAsState(
        targetValue = restartTick * 360f,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "coui-restart-rotation",
    )

    fun switchTo(index: Int) {
        if (pagerState.currentPage == index) return
        scope.launch {
            pagerState.animateScrollToPage(
                page = index,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            )
        }
    }

    CouiPagerBackHandler(pagerState) { switchTo(0) }

    val bottomRenderer = remember {
        if (Build.VERSION.SDK_INT >= 34) runCatching { CouiFloatingRenderer() }.getOrNull() else null
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = {
            CouiTopBar(
                pagerState = pagerState,
                navigationItems = navigationItems,
                restartRotation = restartRotation,
                onRestart = {
                    restartTick++
                    onRestartWeChat()
                },
            )
        },
        bottomBar = {
            CouiBottomBar(
                pagerState = pagerState,
                navigationItems = navigationItems,
                bottomRenderer = bottomRenderer,
                onSelect = { index: Int -> switchTo(index) },
            )
        },
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.Top,

            beyondViewportPageCount = navigationItems.size - 1,
        ) { page ->
            when (page) {
                0 -> CouiHomePage(moduleStatus, padding)
                1 -> CouiFeaturesPage(padding)
                else -> CouiAboutPage(padding, uiStyle, onStyleSelected)
            }
        }
    }
}

@Composable
private fun CouiPagerBackHandler(
    pagerState: androidx.compose.foundation.pager.PagerState,
    onBack: () -> Unit,
) {
    BackHandler(enabled = pagerState.currentPage != 0, onBack = onBack)
}

@Composable
private fun CouiTopBar(
    pagerState: androidx.compose.foundation.pager.PagerState,
    navigationItems: List<CouiNavigationItem>,
    restartRotation: Float,
    onRestart: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background)
            .statusBarsPadding()
            .height(52.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            BasicText(
                text = navigationItems[pagerState.currentPage].title,
                style = LocalCouiTextStyle.current,
            )
        }
        CouiActionIconButton(
            onClick = onRestart,
            icon = CouiIcons.Filled.Transfer,
            contentDescription = stringResource(R.string.action_restart_wechat),
            modifier = Modifier.graphicsLayer { rotationZ = restartRotation },
        )
    }
}

@Composable
private fun CouiBottomBar(
    pagerState: androidx.compose.foundation.pager.PagerState,
    navigationItems: List<CouiNavigationItem>,
    bottomRenderer: CouiFloatingRenderer?,
    onSelect: (Int) -> Unit,
) {
    val selectedIndex = pagerState.currentPage
    if (bottomRenderer != null) {
        val dark = CouiTheme.isDark
        val baseMaterial = CouiNavigationBarDefaults.material(dark = dark)
        val navMaterial = remember(baseMaterial) { baseMaterial.copy(blurRadius = 0f) }
        NavigationBar(
            renderer = bottomRenderer,
            items = navigationItems,
            selectedIndex = selectedIndex,
            material = navMaterial,
            onSelection = onSelect,
        )
    } else {
        CouiPlainBottomBar(
            items = navigationItems,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
        )
    }
}

@Composable
private fun CouiActionIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val source = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .padding(end = 8.dp)
            .size(40.dp)
            .clip(CouiShape(20.dp, 2f))
            .couiButtonFeedback(dark, source, true)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            modifier = modifier.size(24.dp),
            imageVector = icon,
            contentDescription = contentDescription,
        )
    }
}

@Composable
private fun CouiPlainBottomBar(
    items: List<CouiNavigationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors(dark)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val source = remember { MutableInteractionSource() }
            val selected = index == selectedIndex
            val tint = if (selected) colors.accent else colors.summary
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
                    .clip(CouiShape(20.dp, 2f))
                    .couiButtonFeedback(dark, source, true)
                    .clickable(source, indication = null, role = Role.Tab, onClick = { onSelect(index) })
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    modifier = Modifier.size(24.dp),
                    imageVector = if (selected) item.selectedIcon else item.icon,
                    contentDescription = null,
                    tint = tint,
                )
                CouiText(text = item.title, kind = CouiTextKind.ItemSummary, color = tint)
            }
        }
    }
}

@Composable
private fun CouiPageList(
    padding: PaddingValues,
    content: LazyListScope.() -> Unit,
) {
    val overscroll = rememberCouiOverscrollEffect()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(padding),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding() + 4.dp,
            bottom = padding.calculateBottomPadding() + 24.dp,
        ),
        overscrollEffect = overscroll,
        content = content,
    )
}

@Composable
private fun CouiHomePage(status: ModuleStatus, padding: PaddingValues) {
    val colors = CouiPageDefaults.themeColors()
    CouiPageList(padding) {
        item {
            Group {
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = if (status.active) CouiIcons.Filled.ShieldCheck else CouiIcons.Filled.Close,
                            contentDescription = null,
                            tint = if (status.active) colors.accent else MaterialTheme.colorScheme.error,
                        )
                    },
                    title = {
                        CouiText(
                            text = stringResource(
                                if (status.active) R.string.status_active else R.string.status_inactive,
                            ),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = stringResource(
                                if (status.active) R.string.status_active_summary
                                else R.string.status_inactive_summary,
                            ),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                )
            }
        }
        item {
            Image(
                painter = painterResource(R.drawable.home_anime),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .aspectRatio(16f / 9f),
            )
        }
        item {
            Group {
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Filled.Phone,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = {
                        CouiText(
                            text = stringResource(R.string.label_wechat_version),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = status.wechatVersion,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                )
                Divider()
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Filled.Certificate,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = {
                        CouiText(
                            text = stringResource(R.string.label_activation_time),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = status.activatedAt ?: stringResource(R.string.value_unknown),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                )
                Divider()
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Filled.Info,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = {
                        CouiText(
                            text = stringResource(R.string.label_module_version),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = status.moduleVersion,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun CouiFeaturesPage(padding: PaddingValues) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    val primary = remember { primaryFeatures() }
    val groups = remember { featureGroups() }

    val allFeatures = remember(primary, groups) {
        primary + groups.flatMap { it.features }
    }
    val states = remember(allFeatures, prefs) {
        mutableStateMapOf<String, Boolean>().apply {
            allFeatures.forEach { spec ->
                put(spec.key, prefs.getBoolean(spec.key, spec.default))
            }
        }
    }

    fun setFeature(spec: FeatureSpec, checked: Boolean) {
        states[spec.key] = checked
        prefs.edit().putBoolean(spec.key, checked).apply()
    }

    val groupSheet = remember { mutableStateOf(false) }
    var activeGroup by remember { mutableStateOf<FeatureGroup?>(null) }
    val beautifySheet = remember { mutableStateOf(false) }
    val avatarSheet = remember { mutableStateOf(false) }
    CouiPageList(padding) {
        item {
            Group(title = stringResource(R.string.section_primary)) {
                primary.forEachIndexed { index, spec ->
                    CouiFeatureSwitchRow(
                        spec = spec,
                        checked = states[spec.key] ?: spec.default,
                        onCheckedChange = { setFeature(spec, it) },
                    )
                    if (index != primary.lastIndex) Divider()
                }
            }
        }
        item {
            Group(title = stringResource(R.string.section_more_settings)) {
                groups.forEachIndexed { index, group ->
                    Item(
                        icon = {
                            Icon(
                                modifier = Modifier.size(CouiPageDefaults.iconSize),
                                imageVector = couiGroupIcon(group.titleRes),
                                contentDescription = null,
                                tint = colors.accent,
                            )
                        },
                        title = {
                            CouiText(
                                text = stringResource(group.titleRes),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        },
                        trailing = { CouiChevron() },
                        onClick = {
                            if (group.titleRes == R.string.section_beautify) {
                                beautifySheet.value = true
                            } else {
                                activeGroup = group
                                groupSheet.value = true
                            }
                        },
                    )
                    if (index != groups.lastIndex) Divider()
                }
                Divider()
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Filled.UserCircle,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = {
                        CouiText(
                            text = stringResource(R.string.avatar_title),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    trailing = { CouiChevron() },
                    onClick = { avatarSheet.value = true },
                )
            }
        }
    }

    BottomSheet(
        visible = groupSheet,
        titleContent = {
            activeGroup?.let { group ->
                CouiText(
                    text = stringResource(group.titleRes),
                    kind = CouiTextKind.SheetTitle,
                )
            }
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.dialog_done),
            onClick = { groupSheet.value = false },
        ),
        onDismissRequest = { groupSheet.value = false },
    ) {
        val group = activeGroup
        if (group != null) {
            Group {
                group.features.forEachIndexed { index, spec ->
                    CouiFeatureSwitchRow(
                        spec = spec,
                        checked = states[spec.key] ?: spec.default,
                        onCheckedChange = { setFeature(spec, it) },
                    )
                    if (index != group.features.lastIndex) {
                        Divider()
                    }
                }
            }
        }
    }

    var glassEnabled by remember {
        mutableStateOf(prefs.getBoolean(Prefs.LIQUID_GLASS_ENABLED, false))
    }
    LaunchedEffect(beautifySheet.value) {
        if (beautifySheet.value) {
            glassEnabled = prefs.getBoolean(Prefs.LIQUID_GLASS_ENABLED, false)
        }
    }
    BottomSheet(
        visible = beautifySheet,
        titleContent = {
            CouiText(text = stringResource(R.string.section_beautify), kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.dialog_done),
            onClick = { beautifySheet.value = false },
        ),
        onDismissRequest = { beautifySheet.value = false },
    ) {
        Group {
            CouiSwitchRow(
                title = stringResource(R.string.feature_liquid_glass),
                icon = CouiIcons.Filled.GridSliders,
                checked = glassEnabled,
                onCheckedChange = {
                    glassEnabled = it
                    prefs.edit().putBoolean(Prefs.LIQUID_GLASS_ENABLED, it).apply()
                },
            )
        }
    }

    CouiAvatarSheet(visible = avatarSheet)
}

@Composable
private fun CouiFeatureSwitchRow(
    spec: FeatureSpec,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    CouiSwitchRow(
        title = stringResource(spec.titleRes),
        icon = couiFeatureIcon(spec.titleRes),
        checked = checked,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
private fun CouiSwitchRow(
    title: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors(dark)
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    Item(
        modifier = modifier
            .couiButtonFeedback(dark, source, true, list = true)
            .toggleable(checked, source, null, true, Role.Switch) { target ->
                view.performCouiHapticFeedback(CouiHapticFeedback.Switch)
                onCheckedChange(target)
            },
        icon = {
            Icon(
                modifier = Modifier.size(CouiPageDefaults.iconSize),
                imageVector = icon,
                contentDescription = null,
                tint = colors.accent,
            )
        },
        title = {
            CouiText(text = title, kind = CouiTextKind.ItemTitle, color = colors.title)
        },
        trailing = {
            Switch(
                modifier = Modifier.padding(start = 16.dp),
                checked = checked,
                onCheckedChange = null,
                dark = dark,
                interactionSource = source,
                onDragCheckedChange = onCheckedChange,
            )
        },
    )
}

@Composable
private fun CouiChevron() {
    val dark = CouiTheme.isDark
    Icon(
        modifier = Modifier.size(16.dp),
        imageVector = CouiIcons.Filled.Next,
        contentDescription = null,
        tint = if (dark) androidx.compose.ui.graphics.Color(0x66FFFFFF)
        else androidx.compose.ui.graphics.Color(0x66000000),
    )
}

@Composable
private fun couiFeatureIcon(titleRes: Int): ImageVector = when (titleRes) {
    R.string.feature_recall_master -> CouiIcons.Filled.ShieldCheck
    R.string.feature_notice -> CouiIcons.Filled.Bell
    R.string.feature_outgoing -> CouiIcons.Filled.Send
    R.string.feature_moments -> CouiIcons.Filled.Photo
    R.string.feature_moments_ads -> CouiIcons.Filled.Close
    R.string.feature_moments_original -> CouiIcons.Filled.Photo
    R.string.feature_moments_fake_likes -> CouiIcons.Filled.Favorite
    R.string.feature_moments_comments -> CouiIcons.Filled.BookOpen
    R.string.feature_liquid_glass -> CouiIcons.Filled.GridSliders
    R.string.feature_biz_message_list -> CouiIcons.Filled.BookOpen
    R.string.feature_voice_forward -> CouiIcons.Filled.Send
    R.string.feature_grouping -> CouiIcons.Filled.ListFilter
    R.string.feature_group_unread -> CouiIcons.Filled.Bell
    R.string.feature_group_official -> CouiIcons.Filled.Users
    else -> CouiIcons.Filled.Info
}

@Composable
private fun couiGroupIcon(titleRes: Int): ImageVector = when (titleRes) {
    R.string.section_advanced -> CouiIcons.Filled.ShieldCheck
    R.string.section_moments -> CouiIcons.Filled.Photo
    R.string.section_beautify -> CouiIcons.Filled.GridSliders
    R.string.section_grouping -> CouiIcons.Filled.ListFilter
    R.string.section_other -> CouiIcons.Filled.Grid
    else -> CouiIcons.Filled.Info
}

@Composable
private fun CouiAvatarSheet(visible: androidx.compose.runtime.MutableState<Boolean>) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var avatars by remember { mutableStateOf(uiReadAvatarMap(prefs)) }
    var names by remember { mutableStateOf(uiReadAvatarNames(prefs)) }
    var contacts by remember { mutableStateOf<List<AvatarContact>>(emptyList()) }
    var requestNonce by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<AvatarContact?>(null) }
    var query by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val target = pending
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val base64 = withContext(Dispatchers.IO) { uiEncodeAvatar(context, uri) }
            if (base64.isNullOrBlank()) {
                Log.e("ShanhaiAvatar", "encode failed, uri=$uri")
                Toast.makeText(context, R.string.avatar_encode_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            withContext(Dispatchers.IO) {
                uiSaveCustomAvatar(context, target.username, target.display, base64)
            }
            Log.i("ShanhaiAvatar", "avatar saved for ${target.username}, base64=${base64.length}")
            avatars = uiReadAvatarMap(prefs)
            names = uiReadAvatarNames(prefs)
            Toast.makeText(context, R.string.avatar_saved, Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(visible.value, requestNonce) {
        if (!visible.value) return@DisposableEffect onDispose {}
        val requestId = UUID.randomUUID().toString()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.getStringExtra(Core.EXTRA_REQUEST_ID) != requestId) return
                val raw = intent.getStringExtra(Core.EXTRA_CONTACTS) ?: return
                contacts = runCatching {
                    val array = JSONArray(raw)
                    buildList {
                        for (i in 0 until array.length()) {
                            val item = array.optJSONObject(i) ?: continue
                            val username = item.optString("username")
                            if (username.isBlank()) continue
                            val display = item.optString("display").ifBlank { username }
                            add(AvatarContact(username, display))
                        }
                    }
                }.getOrDefault(emptyList())
                Log.i("ShanhaiAvatar", "收到好友列表：${contacts.size} 条")
            }
        }
        val filter = IntentFilter(Core.ACTION_CONTACTS_RESULT)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }
        context.sendBroadcast(
            Intent(Core.ACTION_REQUEST_CONTACTS)
                .setPackage(Core.HOST_PACKAGE)
                .putExtra(Core.EXTRA_REQUEST_ID, requestId),
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    LaunchedEffect(visible.value) {
        if (visible.value) {
            avatars = uiReadAvatarMap(prefs)
            names = uiReadAvatarNames(prefs)
            query = ""
            requestNonce++
        }
    }

    val filtered = remember(query, contacts) {
        if (query.isBlank()) {
            contacts
        } else {
            contacts.filter {
                it.display.contains(query, ignoreCase = true) ||
                    it.username.contains(query, ignoreCase = true)
            }
        }
    }

    BottomSheet(
        visible = visible,
        sheetHeight = 640.dp,
        scrollableContent = false,
        titleContent = {
            CouiText(text = stringResource(R.string.avatar_title), kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.dialog_done),
            onClick = { visible.value = false },
        ),
        onDismissRequest = { visible.value = false },
    ) {
        val colors = CouiPageDefaults.themeColors()
        Column(modifier = Modifier.fillMaxSize()) {
            Group {
                CouiTextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.avatar_search),
                    leading = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Outlined.Search,
                            contentDescription = null,
                        )
                    },
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = CouiPageDefaults.horizontalMargin)
                    .clip(CouiPageDefaults.shape)
                    .background(colors.card),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    overscrollEffect = rememberCouiOverscrollEffect(),
                ) {
                    if (avatars.isNotEmpty()) {
                        items(avatars.keys.toList(), key = { "configured-$it" }) { username ->
                            Item(
                                title = {
                                    CouiText(
                                        text = names[username] ?: username,
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                },
                                summary = {
                                    CouiText(
                                        text = username,
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                                trailing = {
                                    CouiButton(
                                        onClick = {
                                            uiRemoveCustomAvatar(context, username)
                                            avatars = uiReadAvatarMap(prefs)
                                            names = uiReadAvatarNames(prefs)
                                        },
                                        style = CouiButtonStyle.Transparent,
                                    ) {
                                        M3Text(stringResource(R.string.avatar_clear))
                                    }
                                },
                            )
                            Divider()
                        }
                    }

                    if (filtered.isEmpty()) {
                        item(key = "no-contacts") {
                            Item(
                                title = {
                                    CouiText(
                                        text = stringResource(R.string.avatar_no_contacts),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            )
                        }
                        item(key = "retry") {
                            CouiButton(
                                onClick = { requestNonce++ },
                                style = CouiButtonStyle.Secondary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                M3Text(stringResource(R.string.avatar_retry))
                            }
                        }
                    } else {
                        items(filtered, key = { "contact-${it.username}" }) { contact ->
                            Item(
                                title = {
                                    CouiText(
                                        text = contact.display,
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                },
                                summary = {
                                    CouiText(
                                        text = contact.username,
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                                trailing = {
                                    if (avatars.containsKey(contact.username)) {
                                        CouiText(
                                            text = stringResource(R.string.avatar_set),
                                            kind = CouiTextKind.ItemValue,
                                            color = colors.accent,
                                        )
                                    }
                                },
                                onClick = {
                                    pending = contact
                                    imagePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                            Divider()
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CouiAboutPage(
    padding: PaddingValues,
    uiStyle: UiStyle,
    onStyleSelected: (UiStyle) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val colors = CouiPageDefaults.themeColors()
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLogDialog by remember { mutableStateOf(false) }
    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = rememberCouiDialogMaterial()

    CouiPageList(padding) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 28.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(R.drawable.developer_avatar),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape),
                )
                Spacer(Modifier.height(10.dp))
                M3Text(
                    text = stringResource(R.string.developer_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.title,
                )
                M3Text(
                    text = stringResource(R.string.developer_role),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.summary,
                )
            }
        }
        item {
            Group(title = stringResource(R.string.section_friend_links)) {
                CouiLinkItem(
                    title = stringResource(R.string.link_miuix),
                    summary = stringResource(R.string.link_miuix_summary),
                    icon = CouiIcons.Outlined.LayoutSpliced,
                    onClick = { uriHandler.openUri("https://github.com/compose-miuix-ui/miuix") },
                )
                Divider()
                CouiLinkItem(
                    title = stringResource(R.string.link_coui),
                    summary = stringResource(R.string.link_coui_summary),
                    icon = CouiIcons.Filled.Grid,
                    onClick = { uriHandler.openUri("https://github.com/ItosEO/COUI-Kit") },
                )
            }
        }
        item {
            Group(title = stringResource(R.string.section_appearance)) {
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Outlined.DarkLight,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = {
                        CouiText(
                            text = stringResource(R.string.theme_title),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = uiStyle.displayName,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                    trailing = { CouiChevron() },
                    onClick = { showThemeDialog = true },
                )
            }
        }
        item {
            Group(title = stringResource(R.string.log_title)) {
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Outlined.Info,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = {
                        CouiText(
                            text = stringResource(R.string.log_title),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = stringResource(R.string.log_summary),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                    trailing = { CouiChevron() },
                    onClick = { showLogDialog = true },
                )
            }
        }
    }

    SingleChoiceDialog(
        visible = showThemeDialog,
        title = stringResource(R.string.theme_title),
        items = UiStyle.entries.map { style ->
            CouiSingleChoiceItem(style.storageValue, style.displayName)
        },
        selectedValue = uiStyle.storageValue,
        onItemSelected = { value ->
            showThemeDialog = false
            val style = UiStyle.fromStored(value)
            if (style != uiStyle) onStyleSelected(style)
        },
        onDismissRequest = { showThemeDialog = false },
        backdrop = windowBackdrop,
        material = dialogMaterial,
    )

    Dialog(
        visible = showLogDialog,
        onDismissRequest = { showLogDialog = false },
        title = stringResource(R.string.log_title),
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.log_export),
            onClick = {
                showLogDialog = false
                Thread {
                    val path = LogExport.export(context)
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(
                            context,
                            if (path != null) context.getString(R.string.log_export_done, path) else context.getString(R.string.log_export_failed),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }.start()
            },
        ),
        dismissAction = CouiDialogAction(stringResource(R.string.dialog_done), { showLogDialog = false }),
        backdrop = windowBackdrop,
        material = dialogMaterial,
    )
}

@Composable
private fun CouiLinkItem(
    title: String,
    summary: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    Item(
        icon = {
            Icon(
                modifier = Modifier.size(CouiPageDefaults.iconSize),
                imageVector = icon,
                contentDescription = null,
                tint = colors.accent,
            )
        },
        title = {
            CouiText(text = title, kind = CouiTextKind.ItemTitle, color = colors.title)
        },
        summary = {
            CouiText(text = summary, kind = CouiTextKind.ItemSummary, color = colors.summary)
        },
        trailing = { CouiChevron() },
        onClick = onClick,
    )
}
