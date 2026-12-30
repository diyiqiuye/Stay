package com.stay.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.stay.R
import com.stay.core.Core
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.preference.GlasmioPreferenceEntry
import io.github.neoruaa.glasmio.scaffold.GlasmioPinnedListPage
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.UUID

internal enum class ContactSelectorSource {
    CONTACTS,
    CONVERSATIONS,
}

 



@Composable
internal fun UnifiedContactSelector(
    style: UiStyle,
    title: String,
    onBack: () -> Unit,
    source: ContactSelectorSource = ContactSelectorSource.CONTACTS,
    prefsKey: String? = null,
    selected: Set<String> = emptySet(),
    onToggle: ((String, Boolean) -> Unit)? = null,
    avatarMode: Boolean = false,
    emptyText: String? = null,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("all") }

    val (contacts, loading) = when (source) {
        ContactSelectorSource.CONTACTS -> rememberContactSelectorContacts()
        ContactSelectorSource.CONVERSATIONS -> rememberConversationSelectorContacts()
    }

    var storedSelected by remember(prefsKey) {
        mutableStateOf(
            prefsKey?.let { key -> prefs.getStringSet(key, emptySet())?.toSet() } ?: emptySet(),
        )
    }
    var avatars by remember { mutableStateOf(uiReadAvatarMap(prefs)) }
    var pendingAvatar by remember { mutableStateOf<AvatarContact?>(null) }
    val scope = rememberCoroutineScope()

    val selectedNow = when {
        avatarMode -> avatars.keys
        prefsKey != null -> storedSelected
        else -> selected
    }

    val toggle: (String, Boolean) -> Unit = { username, checked ->
        when {
            avatarMode -> Unit
            prefsKey != null -> {
                val next = if (checked) storedSelected + username else storedSelected - username
                storedSelected = next
                prefs.edit().putStringSet(prefsKey, next).apply()
            }
            onToggle != null -> onToggle(username, checked)
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val target = pendingAvatar
        pendingAvatar = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val base64 = withContext(Dispatchers.IO) { uiEncodeAvatar(context, uri) }
            if (base64.isNullOrBlank()) {
                Toast.makeText(context, R.string.avatar_encode_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            withContext(Dispatchers.IO) {
                uiSaveCustomAvatar(context, target.username, target.display, base64)
            }
            avatars = uiReadAvatarMap(prefs)
            Toast.makeText(context, R.string.avatar_saved, Toast.LENGTH_SHORT).show()
        }
    }

    val pickAvatar: (AvatarContact) -> Unit = { contact ->
        pendingAvatar = contact
        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    val removeAvatar: (AvatarContact) -> Unit = { contact ->
        uiRemoveCustomAvatar(context, contact.username)
        avatars = uiReadAvatarMap(prefs)
    }

    val filtered = remember(query, contacts, category, selectedNow) {
        val categorized = when (category) {
            "groups" -> contacts.filter { it.username.endsWith("@chatroom") }
            "friends" -> contacts.filterNot { it.username.endsWith("@chatroom") }
            else -> contacts
        }
        val matched = if (query.isBlank()) {
            categorized
        } else {
            categorized.filter {
                it.display.contains(query, ignoreCase = true) ||
                    it.username.contains(query, ignoreCase = true)
            }
        }
        sortedContactList(matched, selectedNow)
    }

    val resolvedEmptyText = emptyText ?: stringResource(R.string.avatar_no_contacts)
    val noMatchText = stringResource(R.string.contact_no_match)
    val loadingText = stringResource(R.string.selector_loading)
    val searchHint = stringResource(R.string.contact_search_hint)
    val filters = listOf(
        "all" to stringResource(R.string.contact_filter_all),
        "friends" to stringResource(R.string.contact_filter_friends),
        "groups" to stringResource(R.string.contact_filter_groups),
    )

    when (style) {
        UiStyle.GLASMIO -> GlasmioContactSelectorContent(
            title = title,
            onBack = onBack,
            query = query,
            onQueryChange = { query = it },
            category = category,
            onCategoryChange = { category = it },
            filters = filters,
            searchHint = searchHint,
            loading = loading && contacts.isEmpty(),
            loadingText = loadingText,
            contactsEmpty = contacts.isEmpty(),
            emptyText = resolvedEmptyText,
            noMatchText = noMatchText,
            filtered = filtered,
            selected = selectedNow,
            avatarMode = avatarMode,
            avatars = avatars,
            onToggle = toggle,
            onPickAvatar = pickAvatar,
            onRemoveAvatar = removeAvatar,
        )
        UiStyle.MIUIX -> MiuixContactSelectorContent(
            title = title,
            onBack = onBack,
            query = query,
            onQueryChange = { query = it },
            category = category,
            onCategoryChange = { category = it },
            filters = filters,
            searchHint = searchHint,
            loading = loading && contacts.isEmpty(),
            loadingText = loadingText,
            contactsEmpty = contacts.isEmpty(),
            emptyText = resolvedEmptyText,
            noMatchText = noMatchText,
            filtered = filtered,
            selected = selectedNow,
            avatarMode = avatarMode,
            avatars = avatars,
            onToggle = toggle,
            onPickAvatar = pickAvatar,
            onRemoveAvatar = removeAvatar,
        )
    }
}

@Composable
private fun rememberContactSelectorContacts(): Pair<List<AvatarContact>, Boolean> {
    val context = LocalContext.current
    var contacts by remember { mutableStateOf<List<AvatarContact>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var requestNonce by remember { mutableIntStateOf(0) }

    DisposableEffect(requestNonce) {
        loading = true
        val requestId = UUID.randomUUID().toString()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.getStringExtra(Core.EXTRA_REQUEST_ID) != requestId) return
                val raw = intent.getStringExtra(Core.EXTRA_CONTACTS) ?: return
                contacts = parseContacts(raw)
                loading = false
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
                .putExtra(Core.EXTRA_REQUEST_ID, requestId)
                .putExtra(Core.EXTRA_CONTACTS_INCLUDE_GROUPS, true),
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    LaunchedEffect(requestNonce) {
        delay(9_500L)
        loading = false
    }
    return contacts to loading
}

@Composable
private fun rememberConversationSelectorContacts(): Pair<List<AvatarContact>, Boolean> {
    val context = LocalContext.current
    var contacts by remember { mutableStateOf<List<AvatarContact>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        uiFetchConversations(context) { list ->
            contacts = list.map { (username, display) -> AvatarContact(username, display) }
            loading = false
        }
    }
    return contacts to loading
}

private fun parseContacts(raw: String): List<AvatarContact> = runCatching {
    val array = JSONArray(raw)
    buildList {
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val username = item.optString("username")
            if (username.isBlank()) continue
            add(AvatarContact(username, item.optString("display").ifBlank { username }))
        }
    }
}.getOrDefault(emptyList())

@Composable
private fun GlasmioContactSelectorContent(
    title: String,
    onBack: () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    category: String,
    onCategoryChange: (String) -> Unit,
    filters: List<Pair<String, String>>,
    searchHint: String,
    loading: Boolean,
    loadingText: String,
    contactsEmpty: Boolean,
    emptyText: String,
    noMatchText: String,
    filtered: List<AvatarContact>,
    selected: Set<String>,
    avatarMode: Boolean,
    avatars: Map<String, String>,
    onToggle: (String, Boolean) -> Unit,
    onPickAvatar: (AvatarContact) -> Unit,
    onRemoveAvatar: (AvatarContact) -> Unit,
) {
    val colors = GlasmioTheme.colors
    GlasmioPinnedListPage(
        title = title,
        onNavigateBack = onBack,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            GlasmioTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = searchHint,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        item {
            GlasmioSegmentedControl(
                items = filters,
                selected = category,
                onSelected = onCategoryChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
        when {
            loading -> item {
                MaterialText(
                    text = loadingText,
                    color = colors.secondaryContent,
                    modifier = Modifier.padding(16.dp),
                )
            }
            filtered.isEmpty() -> item {
                MaterialText(
                    text = if (contactsEmpty) emptyText else noMatchText,
                    color = colors.secondaryContent,
                    modifier = Modifier.padding(16.dp),
                )
            }
            else -> item {
                GlasmioGroupedList {
                    filtered.forEachIndexed { index, contact ->
                        val checked = contact.username in selected
                        val hasAvatar = avatarMode && avatars.containsKey(contact.username)
                        GlasmioPreferenceEntry(
                            title = {
                                MaterialText(contact.display, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            description = contact.username,
                            trailingContent = {
                                if (avatarMode) {
                                    if (hasAvatar) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            MaterialText(
                                                text = stringResource(R.string.avatar_set),
                                                fontSize = 12.sp,
                                                color = colors.accent,
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .clickable { onRemoveAvatar(contact) },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                SfIcon(
                                                    "trash.fill",
                                                    contentDescription = stringResource(R.string.avatar_clear),
                                                    size = 16.dp,
                                                    tint = colors.destructive,
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    GlasmioSwitch(
                                        checked = checked,
                                        onCheckedChange = { next -> onToggle(contact.username, next) },
                                    )
                                }
                            },
                            onClick = {
                                if (avatarMode) onPickAvatar(contact)
                                else onToggle(contact.username, !checked)
                            },
                            showTopSeparator = index != 0,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiuixContactSelectorContent(
    title: String,
    onBack: () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    category: String,
    onCategoryChange: (String) -> Unit,
    filters: List<Pair<String, String>>,
    searchHint: String,
    loading: Boolean,
    loadingText: String,
    contactsEmpty: Boolean,
    emptyText: String,
    noMatchText: String,
    filtered: List<AvatarContact>,
    selected: Set<String>,
    avatarMode: Boolean,
    avatars: Map<String, String>,
    onToggle: (String, Boolean) -> Unit,
    onPickAvatar: (AvatarContact) -> Unit,
    onRemoveAvatar: (AvatarContact) -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = title,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = MiuixIcons.Back,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            TextField(
                value = query,
                onValueChange = onQueryChange,
                label = searchHint,
                useLabelAsPlaceholder = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filters.forEach { (value, label) ->
                    val isSelected = category == value
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) MiuixTheme.colorScheme.primary
                                else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                            )
                            .clickable { onCategoryChange(value) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        MiuixText(
                            text = label,
                            style = MiuixTheme.textStyles.body2,
                            color = if (isSelected) Color.White else MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            when {
                loading -> Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    BasicComponent(title = loadingText)
                }
                filtered.isEmpty() -> Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    BasicComponent(title = if (contactsEmpty) emptyText else noMatchText)
                }
                else -> Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        itemsIndexed(filtered, key = { _, contact -> contact.username }) { index, contact ->
                            val checked = contact.username in selected
                            val hasAvatar = avatarMode && avatars.containsKey(contact.username)
                            BasicComponent(
                                title = contact.display,
                                summary = contact.username,
                                endActions = {
                                    if (avatarMode) {
                                        if (hasAvatar) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                MiuixText(
                                                    text = stringResource(R.string.avatar_set),
                                                    style = MiuixTheme.textStyles.body2,
                                                    color = MiuixTheme.colorScheme.primary,
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                MiuixText(
                                                    text = stringResource(R.string.avatar_clear),
                                                    style = MiuixTheme.textStyles.body2,
                                                    color = MiuixTheme.colorScheme.primary,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable { onRemoveAvatar(contact) }
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    } else {
                                        Switch(
                                            checked = checked,
                                            onCheckedChange = { next -> onToggle(contact.username, next) },
                                        )
                                    }
                                },
                                onClick = {
                                    if (avatarMode) onPickAvatar(contact)
                                    else onToggle(contact.username, !checked)
                                },
                            )
                            if (index != filtered.lastIndex) {
                                HorizontalDivider(Modifier.padding(start = 16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MiuixSelectorOverlay(
    show: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!show) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.background),
        ) {
            content()
        }
    }
}
