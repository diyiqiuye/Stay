package com.stay.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.stay.R
import com.stay.core.Core
import com.stay.core.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarDisplayMode
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Blocklist
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Community
import top.yukonga.miuix.kmp.icon.extended.Contacts
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.HorizontalSplit
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Messages
import top.yukonga.miuix.kmp.icon.extended.Notes
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Photos
import top.yukonga.miuix.kmp.icon.extended.Reset
import top.yukonga.miuix.kmp.icon.extended.Send
import top.yukonga.miuix.kmp.icon.extended.Sort
import top.yukonga.miuix.kmp.icon.extended.Stopwatch
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val status = mutableStateOf(ModuleStatus())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ensureFeatureDefaults()
        status.value = readStatus()
        setContent {
            var uiStyle by remember { mutableStateOf(UiStyleStore.read(this@MainActivity)) }
            when (uiStyle) {
                UiStyle.MIUIX -> MiuixAppTheme {
                    ModuleHome(
                        moduleStatus = status.value,
                        uiStyle = uiStyle,
                        onStyleSelected = { style ->
                            UiStyleStore.write(this@MainActivity, style)
                            uiStyle = style
                        },
                    )
                }
                UiStyle.COUI -> CouiAppTheme {
                    CouiModuleHome(
                        moduleStatus = status.value,
                        uiStyle = uiStyle,
                        onRestartWeChat = { restartWeChat() },
                        onStyleSelected = { style ->
                            UiStyleStore.write(this@MainActivity, style)
                            uiStyle = style
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        status.value = readStatus()
    }

    private fun readStatus(): ModuleStatus = uiReadModuleStatus(this)

    private fun restartWeChat() = uiRestartWeChat(this)

    @Composable
    private fun MiuixAppTheme(content: @Composable () -> Unit) {
        val controller = remember { ThemeController(ColorSchemeMode.System) }
        MiuixTheme(controller = controller, content = content)
    }

    @Composable
    private fun ModuleHome(
        moduleStatus: ModuleStatus,
        uiStyle: UiStyle,
        onStyleSelected: (UiStyle) -> Unit,
    ) {
        val navigationItems = listOf(
            NavigationItem(stringResource(R.string.tab_home), MiuixIcons.HorizontalSplit),
            NavigationItem(stringResource(R.string.tab_features), MiuixIcons.GridView),
            NavigationItem(stringResource(R.string.tab_about), MiuixIcons.Info),
        )
        val pagerState = rememberPagerState(pageCount = { navigationItems.size })
        val scope = rememberCoroutineScope()
        val topAppBarScrollBehavior = MiuixScrollBehavior()

        var restartTick by remember { mutableIntStateOf(0) }
        val restartRotation by animateFloatAsState(
            targetValue = restartTick * 360f,
            animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
            label = "restart-rotation",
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

        BackHandler(enabled = pagerState.currentPage != 0) {
            switchTo(0)
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = navigationItems[pagerState.currentPage].label,
                    scrollBehavior = topAppBarScrollBehavior,
                    actions = {
                        IconButton(
                            onClick = {
                                restartTick++
                                restartWeChat()
                            },
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Reset,
                                contentDescription = stringResource(R.string.action_restart_wechat),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.graphicsLayer { rotationZ = restartRotation },
                            )
                        }
                    },
                )
            },
            bottomBar = {
                FloatingNavigationBar(
                    mode = FloatingNavigationBarDisplayMode.IconAndText,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(40.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        navigationItems.forEachIndexed { index, item ->
                            FloatingNavigationBarItem(
                                selected = pagerState.currentPage == index,
                                onClick = { switchTo(index) },
                                icon = item.icon,
                                label = item.label,
                            )
                        }
                    }
                }
            },
        ) { padding ->
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.Top,
            ) { page ->
                when (page) {
                    0 -> HomePage(moduleStatus, padding, topAppBarScrollBehavior)
                    1 -> FeaturesPage(padding, topAppBarScrollBehavior)
                    else -> AboutPage(padding, topAppBarScrollBehavior, uiStyle, onStyleSelected)
                }
            }
        }
    }

    @Composable
    private fun HomePage(
        status: ModuleStatus,
        padding: PaddingValues,
        scrollBehavior: ScrollBehavior,
    ) {
        PageList(padding, scrollBehavior) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    BasicComponent(
                        title = stringResource(
                            if (status.active) R.string.status_active else R.string.status_inactive
                        ),
                        summary = stringResource(
                            if (status.active) R.string.status_active_summary
                            else R.string.status_inactive_summary
                        ),
                        startAction = {
                            Icon(
                                imageVector = if (status.active) MiuixIcons.Ok else MiuixIcons.Close,
                                contentDescription = null,
                                tint = if (status.active) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.error
                                },
                            )
                        },
                    )
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
            item {
                Image(
                    painter = painterResource(R.drawable.home_anime),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .aspectRatio(16f / 9f),
                )
            }
            item { Spacer(Modifier.height(12.dp)) }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    BasicComponent(
                        title = stringResource(R.string.label_wechat_version),
                        summary = status.wechatVersion,
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Messages,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.label_activation_time),
                        summary = status.activatedAt ?: stringResource(R.string.value_unknown),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Stopwatch,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.label_module_version),
                        summary = status.moduleVersion,
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Info,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                    )
                }
            }
        }
    }

    @Composable
    private fun FeaturesPage(
        padding: PaddingValues,
        scrollBehavior: ScrollBehavior,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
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

        var showGroupDialog by remember { mutableStateOf(false) }
        var activeGroup by remember { mutableStateOf<FeatureGroup?>(null) }
        var showAvatarDialog by remember { mutableStateOf(false) }
        var showBeautifyDialog by remember { mutableStateOf(false) }
        PageList(padding, scrollBehavior) {
            item { SmallTitle(text = stringResource(R.string.section_primary)) }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    primary.forEachIndexed { index, spec ->
                        FeatureSwitch(
                            titleRes = spec.titleRes,
                            icon = spec.icon,
                            checked = states[spec.key] ?: spec.default,
                        ) { setFeature(spec, it) }
                        if (index != primary.lastIndex) {
                            HorizontalDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }

            item { SmallTitle(text = stringResource(R.string.section_more_settings)) }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    groups.forEachIndexed { index, group ->
                        SuperArrow(
                            title = stringResource(group.titleRes),
                            startAction = {
                                Icon(
                                    imageVector = group.icon,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            },
                            onClick = {
                                if (group.titleRes == R.string.section_beautify) {
                                    showBeautifyDialog = true
                                } else {
                                    activeGroup = group
                                    showGroupDialog = true
                                }
                            },
                        )
                        if (index != groups.lastIndex) {
                            HorizontalDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    SuperArrow(
                        title = stringResource(R.string.avatar_title),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Contacts,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        onClick = { showAvatarDialog = true },
                    )
                }
            }
        }

        val group = activeGroup
        SuperDialog(
            show = showGroupDialog,
            title = group?.let { stringResource(it.titleRes) } ?: "",
            onDismissRequest = { showGroupDialog = false },
            onDismissFinished = { if (!showGroupDialog) activeGroup = null },
        ) {
            if (group != null) {
                Column {
                    group.features.forEachIndexed { index, spec ->
                        FeatureSwitch(
                            titleRes = spec.titleRes,
                            icon = spec.icon,
                            checked = states[spec.key] ?: spec.default,
                        ) { setFeature(spec, it) }
                        if (index != group.features.lastIndex) {
                            HorizontalDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        text = stringResource(R.string.dialog_done),
                        onClick = { showGroupDialog = false },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        AvatarManagerDialog(
            show = showAvatarDialog,
            onDismiss = { showAvatarDialog = false },
        )

        BeautifyDialog(
            show = showBeautifyDialog,
            onDismiss = { showBeautifyDialog = false },
        )
    }

    @Composable
    private fun BeautifyDialog(
        show: Boolean,
        onDismiss: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        var glassEnabled by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.LIQUID_GLASS_ENABLED, false))
        }

        SuperDialog(
            show = show,
            title = stringResource(R.string.section_beautify),
            onDismissRequest = onDismiss,
        ) {
            Column {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        checked = glassEnabled,
                        onCheckedChange = {
                            glassEnabled = it
                            prefs.edit().putBoolean(Prefs.LIQUID_GLASS_ENABLED, it).apply()
                        },
                        title = stringResource(R.string.feature_liquid_glass),
                        summary = null,
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.HorizontalSplit,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                    )
                }

                Spacer(Modifier.height(8.dp))
                TextButton(
                    text = stringResource(R.string.dialog_done),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun AvatarManagerDialog(
        show: Boolean,
        onDismiss: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        var avatars by remember { mutableStateOf(readAvatarMap(prefs)) }
        var names by remember { mutableStateOf(readAvatarNames(prefs)) }
        var contacts by remember { mutableStateOf<List<AvatarContact>>(emptyList()) }
        var requestNonce by remember { mutableIntStateOf(0) }
        var pending by remember { mutableStateOf<AvatarContact?>(null) }
        val searchState = remember { TextFieldState() }
        val query = searchState.text.toString()
        val scope = rememberCoroutineScope()

        val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            val target = pending
            if (uri == null || target == null) return@rememberLauncherForActivityResult
            scope.launch {
                val base64 = withContext(Dispatchers.IO) { encodeAvatar(context, uri) }
                if (base64.isNullOrBlank()) {
                    Log.e("ShanhaiAvatar", "encode failed, uri=$uri")
                    Toast.makeText(context, R.string.avatar_encode_failed, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    saveCustomAvatar(context, target.username, target.display, base64)
                }
                Log.i("ShanhaiAvatar", "avatar saved for ${target.username}, base64=${base64.length}")
                avatars = readAvatarMap(prefs)
                names = readAvatarNames(prefs)
                Toast.makeText(context, R.string.avatar_saved, Toast.LENGTH_SHORT).show()
            }
        }

        DisposableEffect(show, requestNonce) {
            if (!show) return@DisposableEffect onDispose {}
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

        SuperDialog(
            show = show,
            title = stringResource(R.string.avatar_title),
            onDismissRequest = onDismiss,
        ) {
            Column {
                TextField(
                    state = searchState,
                    label = stringResource(R.string.avatar_search),
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))

                LazyColumn(modifier = Modifier.heightIn(max = 460.dp)) {
                    if (avatars.isNotEmpty()) {
                        items(avatars.keys.toList(), key = { "configured-$it" }) { username ->
                            BasicComponent(
                                title = names[username] ?: username,
                                summary = username,
                                endActions = {
                                    TextButton(
                                        text = stringResource(R.string.avatar_clear),
                                        onClick = {
                                            removeCustomAvatar(context, username)
                                            avatars = readAvatarMap(prefs)
                                            names = readAvatarNames(prefs)
                                        },
                                    )
                                },
                            )
                        }
                        item(key = "configured-divider") {
                            HorizontalDivider(Modifier.padding(start = 16.dp))
                        }
                    }

                    if (filtered.isEmpty()) {
                        item(key = "no-contacts") {
                            BasicComponent(title = stringResource(R.string.avatar_no_contacts))
                        }
                        item(key = "retry") {
                            TextButton(
                                text = stringResource(R.string.avatar_retry),
                                onClick = { requestNonce++ },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        items(filtered, key = { "contact-${it.username}" }) { contact ->
                            BasicComponent(
                                title = contact.display,
                                summary = contact.username,
                                endActions = {
                                    if (avatars.containsKey(contact.username)) {
                                        Text(
                                            text = stringResource(R.string.avatar_set),
                                            style = MiuixTheme.textStyles.body2,
                                            color = MiuixTheme.colorScheme.primary,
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
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                TextButton(
                    text = stringResource(R.string.dialog_done),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun FeatureSwitch(
        titleRes: Int,
        icon: ImageVector,
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
    ) {
        SuperSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            title = stringResource(titleRes),
            startAction = {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.primary,
                )
            },
        )
    }

    @Composable
    private fun AboutPage(
        padding: PaddingValues,
        scrollBehavior: ScrollBehavior,
        uiStyle: UiStyle,
        onStyleSelected: (UiStyle) -> Unit,
    ) {
        val uriHandler = LocalUriHandler.current
        val context = LocalContext.current
        var showThemeDialog by remember { mutableStateOf(false) }
        var showLogDialog by remember { mutableStateOf(false) }

        PageList(padding, scrollBehavior) {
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
                    Text(
                        text = stringResource(R.string.developer_name),
                        style = MiuixTheme.textStyles.title2,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.developer_role),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.graphicsLayer { alpha = 0.6f },
                    )
                }
            }
            item { SmallTitle(text = stringResource(R.string.section_friend_links)) }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SuperArrow(
                        title = stringResource(R.string.link_miuix),
                        summary = stringResource(R.string.link_miuix_summary),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.GridView,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        onClick = { uriHandler.openUri("https://github.com/compose-miuix-ui/miuix") },
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    SuperArrow(
                        title = stringResource(R.string.link_coui),
                        summary = stringResource(R.string.link_coui_summary),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.GridView,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        onClick = { uriHandler.openUri("https://github.com/ItosEO/COUI-Kit") },
                    )
                }
            }
            item { SmallTitle(text = stringResource(R.string.section_appearance)) }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SuperArrow(
                        title = stringResource(R.string.theme_title),
                        summary = uiStyle.displayName,
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Tune,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        onClick = { showThemeDialog = true },
                    )
                }
            }
            item { SmallTitle(text = stringResource(R.string.log_title)) }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SuperArrow(
                        title = stringResource(R.string.log_title),
                        summary = stringResource(R.string.log_summary),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Notes,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        onClick = { showLogDialog = true },
                    )
                }
            }
        }

        SuperDialog(
            show = showThemeDialog,
            title = stringResource(R.string.theme_title),
            onDismissRequest = { showThemeDialog = false },
        ) {
            Column {
                UiStyle.entries.forEachIndexed { index, style ->
                    BasicComponent(
                        title = style.displayName,
                        onClick = {
                            showThemeDialog = false
                            if (style != uiStyle) onStyleSelected(style)
                        },
                        endActions = {
                            if (style == uiStyle) {
                                Icon(
                                    imageVector = MiuixIcons.Ok,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            }
                        },
                    )
                    if (index != UiStyle.entries.lastIndex) {
                        HorizontalDivider(Modifier.padding(start = 16.dp))
                    }
                }
            }
        }

        SuperDialog(
            show = showLogDialog,
            title = stringResource(R.string.log_title),
            onDismissRequest = { showLogDialog = false },
        ) {
            Column {
                TextButton(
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
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun PageList(
        padding: PaddingValues,
        scrollBehavior: ScrollBehavior,
        content: LazyListScope.() -> Unit,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            content = content,
        )
    }

    private fun modulePreferences(context: Context): SharedPreferences = try {
        @Suppress("DEPRECATION")
        context.getSharedPreferences(Core.MODULE_PREFS_NAME, Context.MODE_WORLD_READABLE)
    } catch (_: SecurityException) {
        context.getSharedPreferences(Core.MODULE_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun ensureFeatureDefaults() {
        val prefs = modulePreferences(this)
        val editor = prefs.edit()
        var changed = false
        val all = primaryFeatures() + featureGroups().flatMap { it.features }

        val baselineKey = "shanhai_config_baseline_v1"
        if (!prefs.contains(baselineKey)) {
            all.forEach { editor.putBoolean(it.key, it.default) }
            editor.putBoolean(Prefs.VERBOSE, false)
            editor.remove("theme_enabled")
            editor.remove("theme_current_id")
            editor.remove("bubble_skin_enabled")
            editor.putBoolean(baselineKey, true)
            changed = true
        } else {
            all.forEach { spec ->
                if (!prefs.contains(spec.key)) {
                    editor.putBoolean(spec.key, spec.default)
                    changed = true
                }
            }
        }
        if (changed) editor.apply()
    }

    private fun readAvatarMap(prefs: SharedPreferences): Map<String, String> =
        readJsonMap(prefs, Core.CUSTOM_AVATARS)

    private fun readAvatarNames(prefs: SharedPreferences): Map<String, String> =
        readJsonMap(prefs, Core.CUSTOM_AVATAR_NAMES)

    private fun readJsonMap(prefs: SharedPreferences, key: String): Map<String, String> {
        val raw = prefs.getString(key, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { name ->
                    val value = obj.optString(name)
                    if (name.isNotBlank() && value.isNotBlank()) put(name, value)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun saveCustomAvatar(
        context: Context,
        username: String,
        display: String,
        base64: String,
    ) {
        val prefs = modulePreferences(context)
        val avatars = readAvatarMap(prefs).toMutableMap().apply { put(username, base64) }
        val names = readAvatarNames(prefs).toMutableMap().apply { put(username, display) }
        writeAvatarConfig(prefs, avatars, names)
    }

    private fun removeCustomAvatar(context: Context, username: String) {
        val prefs = modulePreferences(context)
        val avatars = readAvatarMap(prefs).toMutableMap().apply { remove(username) }
        val names = readAvatarNames(prefs).toMutableMap().apply { remove(username) }
        writeAvatarConfig(prefs, avatars, names)
    }

    private fun writeAvatarConfig(
        prefs: SharedPreferences,
        avatars: Map<String, String>,
        names: Map<String, String>,
    ) {
        val avatarObj = JSONObject().apply { avatars.forEach { (k, v) -> put(k, v) } }
        val nameObj = JSONObject().apply { names.forEach { (k, v) -> put(k, v) } }
        prefs.edit()
            .putString(Core.CUSTOM_AVATARS, avatarObj.toString())
            .putString(Core.CUSTOM_AVATAR_NAMES, nameObj.toString())
            .putString(Core.CUSTOM_AVATAR_REVISION, System.currentTimeMillis().toString())
            .apply()
    }

    private fun encodeAvatar(context: Context, uri: Uri): String? {
        return try {
            val resolver = context.contentResolver
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("openInputStream returned null")
            if (bytes.isEmpty()) throw IllegalStateException("empty image stream")

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                Log.e(
                    "ShanhaiAvatar",
                    "bounds decode failed: mime=${resolver.getType(uri)} size=${bytes.size}",
                )
                return null
            }

            var sample = 1
            while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                ?: throw IllegalStateException("full decode failed ${bounds.outWidth}x${bounds.outHeight}")

            val sourceWidth = source.width
            val sourceHeight = source.height
            val side = minOf(sourceWidth, sourceHeight).coerceAtLeast(1)
            val left = (sourceWidth - side) / 2
            val top = (sourceHeight - side) / 2
            val cropped = Bitmap.createBitmap(source, left, top, side, side)
            val scaled = Bitmap.createScaledBitmap(cropped, 256, 256, true)
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
            val jpeg = out.toByteArray()

            if (source !== cropped) source.recycle()
            if (cropped !== scaled) cropped.recycle()
            scaled.recycle()

            Log.i("ShanhaiAvatar", "encoded ${sourceWidth}x${sourceHeight} -> ${jpeg.size} bytes")
            Base64.encodeToString(jpeg, Base64.NO_WRAP)
        } catch (t: Throwable) {
            Log.e("ShanhaiAvatar", "encodeAvatar exception: $uri", t)
            null
        }
    }
}
