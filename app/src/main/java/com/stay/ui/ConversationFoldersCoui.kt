package com.stay.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.textfield.TextField as CouiTextField
import com.stay.R
import com.stay.core.ConversationFolder
import com.stay.core.ConversationFolderStore
import com.stay.core.ConversationFolderType
import com.stay.core.Prefs

private enum class CouiFolderPage { LIST, EDITOR, PICKER, DELETE }

private val couiFolderTypes = listOf(
    ConversationFolderType.MANUAL,
    ConversationFolderType.PRESET_GROUPS,
    ConversationFolderType.PRESET_OFFICIALS,
    ConversationFolderType.SQL,
)

@Composable
internal fun CouiGroupingDetailSheet(
    visible: MutableState<Boolean>,
    onClosed: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var showUnread by remember { mutableStateOf(false) }
    var includeOfficial by remember { mutableStateOf(false) }
    var allLabel by remember { mutableStateOf("") }
    LaunchedEffect(visible.value) {
        if (visible.value) {
            showUnread = prefs.getBoolean(Prefs.GROUP_SHOW_UNREAD, false)
            includeOfficial = prefs.getBoolean(Prefs.GROUP_INCLUDE_OFFICIAL_UNREAD, false)
            allLabel = prefs.getString(Prefs.GROUP_ALL_LABEL, "").orEmpty()
        }
    }
    BottomSheet(
        visible = visible,
        titleContent = {
            CouiText(text = stringResource(R.string.feature_grouping), kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.dialog_done),
            onClick = {
                visible.value = false
                onClosed()
            },
        ),
        onDismissRequest = {
            visible.value = false
            onClosed()
        },
    ) {
        Group {
            CouiSwitchRow(
                title = stringResource(R.string.feature_group_unread),
                icon = CouiIcons.Filled.Bell,
                checked = showUnread,
                onCheckedChange = {
                    showUnread = it
                    prefs.edit().putBoolean(Prefs.GROUP_SHOW_UNREAD, it).apply()
                },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.feature_group_official),
                icon = CouiIcons.Filled.Users,
                checked = includeOfficial,
                onCheckedChange = {
                    includeOfficial = it
                    prefs.edit().putBoolean(Prefs.GROUP_INCLUDE_OFFICIAL_UNREAD, it).apply()
                },
            )
            Divider()
            CouiTextField(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                value = allLabel,
                onValueChange = {
                    allLabel = it
                    prefs.edit().putString(Prefs.GROUP_ALL_LABEL, it).apply()
                },
                title = stringResource(R.string.group_all_label_title),
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun CouiConversationFoldersSheet(
    visible: MutableState<Boolean>,
    onClosed: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    var page by remember { mutableStateOf(CouiFolderPage.LIST) }
    var folders by remember { mutableStateOf(emptyList<ConversationFolder>()) }
    var addToFolder by remember { mutableStateOf(true) }
    var openConfig by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ConversationFolder?>(null) }
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(ConversationFolderType.MANUAL) }
    var members by remember { mutableStateOf(emptySet<String>()) }
    var selectFields by remember { mutableStateOf("") }
    var whereClause by remember { mutableStateOf("") }
    var conversations by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var pickerLoading by remember { mutableStateOf(false) }
    var pickerRequest by remember { mutableIntStateOf(0) }

    fun refresh() {
        folders = uiConversationFolders(context)
    }

    LaunchedEffect(visible.value) {
        if (visible.value) {
            page = CouiFolderPage.LIST
            addToFolder = prefs.getBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED, true)
            openConfig = prefs.getBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_OPEN_CONFIG, false)
            refresh()
        }
    }

    LaunchedEffect(page, pickerRequest) {
        if (page == CouiFolderPage.PICKER) {
            pickerLoading = true
            conversations = emptyList()
            uiFetchConversations(context) { list ->
                pickerLoading = false
                conversations = list
                if (list.isEmpty()) {
                    Toast.makeText(context, R.string.conversation_folders_load_empty, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun startCreate() {
        editing = null
        name = ""
        type = ConversationFolderType.MANUAL
        members = emptySet()
        selectFields = ""
        whereClause = ""
        page = CouiFolderPage.EDITOR
    }

    fun startEdit(folder: ConversationFolder) {
        editing = folder
        name = folder.name
        type = folder.type
        members = folder.members.toSet()
        selectFields = folder.selectFields
        whereClause = folder.whereClause
        page = CouiFolderPage.EDITOR
    }

    fun saveEditing() {
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            Toast.makeText(context, R.string.conversation_folders_name_required, Toast.LENGTH_SHORT).show()
            return
        }
        val updated = ConversationFolder(
            id = editing?.id ?: ConversationFolderStore.newId(),
            name = trimmed,
            members = if (type == ConversationFolderType.MANUAL) members.toList().sorted() else emptyList(),
            type = type,
            selectFields = selectFields.trim(),
            whereClause = whereClause.trim(),
            pinFlag = editing?.pinFlag ?: 0L,
        )
        uiSaveConversationFolder(context, updated)
        Toast.makeText(context, R.string.conversation_folders_saved, Toast.LENGTH_SHORT).show()
        page = CouiFolderPage.LIST
        refresh()
    }

    val title = when (page) {
        CouiFolderPage.LIST -> stringResource(R.string.feature_conversation_aggregation)
        CouiFolderPage.EDITOR -> stringResource(
            if (editing == null) R.string.conversation_folders_create_title
            else R.string.conversation_folders_edit_title,
        )
        CouiFolderPage.PICKER -> stringResource(R.string.conversation_folders_picker_title, members.size)
        CouiFolderPage.DELETE -> stringResource(R.string.conversation_folders_delete_title)
    }

    BottomSheet(
        visible = visible,
        sheetHeight = 680.dp,
        scrollableContent = false,
        titleContent = {
            CouiText(text = title, kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = when (page) {
                CouiFolderPage.LIST -> stringResource(R.string.dialog_done)
                CouiFolderPage.EDITOR -> stringResource(R.string.conversation_folders_save)
                CouiFolderPage.PICKER -> stringResource(R.string.conversation_folders_confirm)
                CouiFolderPage.DELETE -> stringResource(R.string.fake_location_cancel)
            },
            onClick = {
                when (page) {
                    CouiFolderPage.LIST -> {
                        visible.value = false
                        onClosed()
                    }
                    CouiFolderPage.EDITOR -> saveEditing()
                    CouiFolderPage.PICKER -> page = CouiFolderPage.EDITOR
                    CouiFolderPage.DELETE -> page = CouiFolderPage.EDITOR
                }
            },
        ),
        onDismissRequest = {
            if (page == CouiFolderPage.LIST) {
                visible.value = false
                onClosed()
            } else {
                page = CouiFolderPage.LIST
                refresh()
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            when (page) {
                CouiFolderPage.LIST -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        overscrollEffect = rememberCouiOverscrollEffect(),
                    ) {
                        item {
                            Group {
                                CouiSwitchRow(
                                    title = stringResource(R.string.feature_conversation_add_to_folder),
                                    summary = stringResource(R.string.conversation_add_to_folder_summary),
                                    icon = CouiIcons.Filled.GridSliders,
                                    checked = addToFolder,
                                    onCheckedChange = {
                                        addToFolder = it
                                        prefs.edit()
                                            .putBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED, it)
                                            .apply()
                                    },
                                )
                                Divider()
                                CouiSwitchRow(
                                    title = stringResource(R.string.conversation_add_to_folder_open_config),
                                    summary = stringResource(R.string.conversation_add_to_folder_open_config_summary),
                                    icon = CouiIcons.Filled.GridSliders,
                                    checked = openConfig,
                                    onCheckedChange = {
                                        openConfig = it
                                        prefs.edit()
                                            .putBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_OPEN_CONFIG, it)
                                            .apply()
                                    },
                                )
                            }
                        }
                        item { Spacer(Modifier.height(12.dp)) }
                        item {
                            Group(title = stringResource(R.string.conversation_folders_title)) {
                                if (folders.isEmpty()) {
                                    Item(
                                        title = {
                                            CouiText(
                                                text = stringResource(R.string.conversation_folders_empty),
                                                kind = CouiTextKind.ItemSummary,
                                                color = colors.summary,
                                            )
                                        },
                                    )
                                    Divider()
                                }
                                folders.forEach { folder ->
                                    val summary = if (folder.type == ConversationFolderType.MANUAL) {
                                        context.getString(
                                            R.string.conversation_folders_type_count,
                                            uiConversationFolderTypeLabel(context, folder.type),
                                            folder.members.size,
                                        )
                                    } else {
                                        uiConversationFolderTypeLabel(context, folder.type)
                                    }
                                    Item(
                                        icon = {
                                            Icon(
                                                modifier = Modifier.size(CouiPageDefaults.iconSize),
                                                imageVector = CouiIcons.Filled.ListFilter,
                                                contentDescription = null,
                                                tint = colors.accent,
                                            )
                                        },
                                        title = {
                                            CouiText(
                                                text = folder.name,
                                                kind = CouiTextKind.ItemTitle,
                                                color = colors.title,
                                            )
                                        },
                                        summary = {
                                            CouiText(
                                                text = summary,
                                                kind = CouiTextKind.ItemSummary,
                                                color = colors.summary,
                                            )
                                        },
                                        trailing = { CouiChevron() },
                                        onClick = { startEdit(folder) },
                                    )
                                    Divider()
                                }
                                Item(
                                    icon = {
                                        Icon(
                                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                                            imageVector = CouiIcons.Filled.Send,
                                            contentDescription = null,
                                            tint = colors.accent,
                                        )
                                    },
                                    title = {
                                        CouiText(
                                            text = stringResource(R.string.conversation_folders_new),
                                            kind = CouiTextKind.ItemTitle,
                                            color = colors.title,
                                        )
                                    },
                                    trailing = { CouiChevron() },
                                    onClick = { startCreate() },
                                )
                                Divider()
                                Item(
                                    icon = {
                                        Icon(
                                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                                            imageVector = CouiIcons.Filled.GridSliders,
                                            contentDescription = null,
                                            tint = colors.accent,
                                        )
                                    },
                                    title = {
                                        CouiText(
                                            text = stringResource(R.string.conversation_folders_reload),
                                            kind = CouiTextKind.ItemTitle,
                                            color = colors.title,
                                        )
                                    },
                                    trailing = { CouiChevron() },
                                    onClick = { uiReloadConversationFoldersIndex(context) },
                                )
                            }
                        }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }

                CouiFolderPage.EDITOR -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Group {
                            CouiTextField(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                value = name,
                                onValueChange = { name = it },
                                title = stringResource(R.string.conversation_folders_name),
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Group(title = stringResource(R.string.conversation_folders_type)) {
                            couiFolderTypes.forEach { option ->
                                Item(
                                    title = {
                                        CouiText(
                                            text = uiConversationFolderTypeLabel(context, option),
                                            kind = CouiTextKind.ItemTitle,
                                            color = colors.title,
                                        )
                                    },
                                    trailing = {
                                        if (type == option) {
                                            CouiText(
                                                text = "✓",
                                                kind = CouiTextKind.ItemValue,
                                                color = colors.accent,
                                            )
                                        }
                                    },
                                    onClick = { type = option },
                                )
                                Divider()
                            }
                        }
                        if (type == ConversationFolderType.MANUAL) {
                            Spacer(Modifier.height(12.dp))
                            Group {
                                Item(
                                    icon = {
                                        Icon(
                                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                                            imageVector = CouiIcons.Filled.Users,
                                            contentDescription = null,
                                            tint = colors.accent,
                                        )
                                    },
                                    title = {
                                        CouiText(
                                            text = stringResource(R.string.conversation_folders_members, members.size),
                                            kind = CouiTextKind.ItemTitle,
                                            color = colors.title,
                                        )
                                    },
                                    trailing = { CouiChevron() },
                                    onClick = { page = CouiFolderPage.PICKER },
                                )
                            }
                        }
                        if (type == ConversationFolderType.SQL) {
                            Spacer(Modifier.height(12.dp))
                            Group {
                                CouiTextField(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    value = selectFields,
                                    onValueChange = { selectFields = it },
                                    title = stringResource(R.string.conversation_folders_sql_select),
                                )
                                Divider()
                                CouiTextField(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    value = whereClause,
                                    onValueChange = { whereClause = it },
                                    title = stringResource(R.string.conversation_folders_sql_where),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            CouiText(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                text = stringResource(R.string.conversation_folders_sql_help),
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        if (editing != null) {
                            Group {
                                Item(
                                    icon = {
                                        Icon(
                                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                                            imageVector = CouiIcons.Filled.Close,
                                            contentDescription = null,
                                            tint = colors.accent,
                                        )
                                    },
                                    title = {
                                        CouiText(
                                            text = stringResource(R.string.conversation_folders_delete),
                                            kind = CouiTextKind.ItemTitle,
                                            color = colors.title,
                                        )
                                    },
                                    trailing = { CouiChevron() },
                                    onClick = { page = CouiFolderPage.DELETE },
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }

                CouiFolderPage.PICKER -> {
                    if (pickerLoading) {
                        Group {
                            Item(
                                title = {
                                    CouiText(
                                        text = stringResource(R.string.conversation_folders_loading),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            )
                        }
                    } else if (conversations.isEmpty()) {
                        Group {
                            Item(
                                title = {
                                    CouiText(
                                        text = stringResource(R.string.conversation_folders_load_empty),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Group {
                            Item(
                                title = {
                                    CouiText(
                                        text = stringResource(R.string.avatar_retry),
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.accent,
                                    )
                                },
                                trailing = { CouiChevron() },
                                onClick = { pickerRequest++ },
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            overscrollEffect = rememberCouiOverscrollEffect(),
                        ) {
                            items(conversations, key = { it.first }) { (username, display) ->
                                CouiSwitchRow(
                                    title = display,
                                    summary = username,
                                    icon = CouiIcons.Filled.Users,
                                    checked = username in members,
                                    onCheckedChange = { checked ->
                                        members = if (checked) members + username else members - username
                                    },
                                )
                                Divider()
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                CouiFolderPage.DELETE -> {
                    val target = editing
                    if (target != null) {
                        Spacer(Modifier.height(16.dp))
                        CouiText(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            text = stringResource(R.string.conversation_folders_delete_confirm, target.name),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                        Spacer(Modifier.height(16.dp))
                        Group {
                            Item(
                                icon = {
                                    Icon(
                                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                                        imageVector = CouiIcons.Filled.Close,
                                        contentDescription = null,
                                        tint = colors.accent,
                                    )
                                },
                                title = {
                                    CouiText(
                                        text = stringResource(R.string.conversation_folders_delete),
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                },
                                trailing = { CouiChevron() },
                                onClick = {
                                    uiDeleteConversationFolder(context, target.id)
                                    Toast.makeText(context, R.string.conversation_folders_deleted, Toast.LENGTH_SHORT).show()
                                    editing = null
                                    page = CouiFolderPage.LIST
                                    refresh()
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}
