package com.stay.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.stay.R
import com.stay.core.ConversationFolder
import com.stay.core.ConversationFolderType
import com.stay.core.Prefs
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Notes
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Reset
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class MiuixFolderPage { LIST, EDITOR, PICKER, DELETE }

private val folderTypes = listOf(
    ConversationFolderType.MANUAL,
    ConversationFolderType.PRESET_GROUPS,
    ConversationFolderType.PRESET_OFFICIALS,
    ConversationFolderType.SQL,
)

@Composable
internal fun MiuixGroupingDetailDialog(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var showUnread by remember(show) {
        mutableStateOf(prefs.getBoolean(Prefs.GROUP_SHOW_UNREAD, false))
    }
    var includeOfficial by remember(show) {
        mutableStateOf(prefs.getBoolean(Prefs.GROUP_INCLUDE_OFFICIAL_UNREAD, false))
    }
    var allLabel by remember(show) {
        mutableStateOf(prefs.getString(Prefs.GROUP_ALL_LABEL, "").orEmpty())
    }
    SuperDialog(
        show = show,
        title = stringResource(R.string.feature_grouping),
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                SuperSwitch(
                    checked = showUnread,
                    onCheckedChange = {
                        showUnread = it
                        prefs.edit().putBoolean(Prefs.GROUP_SHOW_UNREAD, it).apply()
                    },
                    title = stringResource(R.string.feature_group_unread),
                )
                HorizontalDivider(Modifier.padding(start = 16.dp))
                SuperSwitch(
                    checked = includeOfficial,
                    onCheckedChange = {
                        includeOfficial = it
                        prefs.edit().putBoolean(Prefs.GROUP_INCLUDE_OFFICIAL_UNREAD, it).apply()
                    },
                    title = stringResource(R.string.feature_group_official),
                )
                HorizontalDivider(Modifier.padding(start = 16.dp))
                TextField(
                    value = allLabel,
                    onValueChange = {
                        allLabel = it
                        prefs.edit().putString(Prefs.GROUP_ALL_LABEL, it).apply()
                    },
                    label = stringResource(R.string.group_all_label_title),
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Text(
                    text = stringResource(R.string.group_all_label_summary),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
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
internal fun MiuixConversationFoldersDialog(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var page by remember(show) { mutableStateOf(MiuixFolderPage.LIST) }
    var folders by remember(show) { mutableStateOf(emptyList<ConversationFolder>()) }
    var addToFolder by remember(show) {
        mutableStateOf(prefs.getBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED, true))
    }
    var openConfig by remember(show) {
        mutableStateOf(prefs.getBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_OPEN_CONFIG, false))
    }
    var editing by remember(show) { mutableStateOf<ConversationFolder?>(null) }
    var name by remember(show) { mutableStateOf("") }
    var type by remember(show) { mutableStateOf(ConversationFolderType.MANUAL) }
    var members by remember(show) { mutableStateOf(emptySet<String>()) }
    var selectFields by remember(show) { mutableStateOf("") }
    var whereClause by remember(show) { mutableStateOf("") }
    var conversations by remember(show) { mutableStateOf(emptyList<Pair<String, String>>()) }
    var pickerLoading by remember(show) { mutableStateOf(false) }
    var pickerRequest by remember(show) { mutableIntStateOf(0) }

    fun refresh() {
        folders = uiConversationFolders(context)
    }

    LaunchedEffect(show) {
        if (show) {
            page = MiuixFolderPage.LIST
            addToFolder = prefs.getBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED, true)
            openConfig = prefs.getBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_OPEN_CONFIG, false)
            refresh()
        }
    }

    LaunchedEffect(page, pickerRequest) {
        if (page == MiuixFolderPage.PICKER) {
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
        page = MiuixFolderPage.EDITOR
    }

    fun startEdit(folder: ConversationFolder) {
        editing = folder
        name = folder.name
        type = folder.type
        members = folder.members.toSet()
        selectFields = folder.selectFields
        whereClause = folder.whereClause
        page = MiuixFolderPage.EDITOR
    }

    val title = when (page) {
        MiuixFolderPage.LIST -> stringResource(R.string.feature_conversation_aggregation)
        MiuixFolderPage.EDITOR -> stringResource(
            if (editing == null) R.string.conversation_folders_create_title
            else R.string.conversation_folders_edit_title,
        )
        MiuixFolderPage.PICKER -> stringResource(R.string.conversation_folders_picker_title, members.size)
        MiuixFolderPage.DELETE -> stringResource(R.string.conversation_folders_delete_title)
    }

    SuperDialog(
        show = show,
        title = title,
        onDismissRequest = {
            if (page == MiuixFolderPage.LIST) {
                onDismiss()
            } else {
                page = MiuixFolderPage.LIST
                refresh()
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            when (page) {
                MiuixFolderPage.LIST -> {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        SuperSwitch(
                            checked = addToFolder,
                            onCheckedChange = {
                                addToFolder = it
                                prefs.edit().putBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED, it).apply()
                            },
                            title = stringResource(R.string.feature_conversation_add_to_folder),
                            summary = stringResource(R.string.conversation_add_to_folder_summary),
                        )
                        HorizontalDivider(Modifier.padding(start = 16.dp))
                        SuperSwitch(
                            checked = openConfig,
                            onCheckedChange = {
                                openConfig = it
                                prefs.edit()
                                    .putBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_OPEN_CONFIG, it)
                                    .apply()
                            },
                            title = stringResource(R.string.conversation_add_to_folder_open_config),
                            summary = stringResource(R.string.conversation_add_to_folder_open_config_summary),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    SmallTitle(text = stringResource(R.string.conversation_folders_title))
                    Card(modifier = Modifier.fillMaxWidth()) {
                        if (folders.isEmpty()) {
                            BasicComponent(
                                title = stringResource(R.string.conversation_folders_empty),
                            )
                            HorizontalDivider(Modifier.padding(start = 16.dp))
                        }
                        folders.forEachIndexed { index, folder ->
                            val count = if (folder.type == ConversationFolderType.MANUAL) {
                                " · " + stringResource(R.string.conversation_folders_type_count, "", folder.members.size)
                            } else {
                                ""
                            }
                            val summary = uiConversationFolderTypeLabel(context, folder.type) + count
                            SuperArrow(
                                title = folder.name,
                                summary = summary,
                                startAction = {
                                    Icon(
                                        imageVector = MiuixIcons.Notes,
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.primary,
                                    )
                                },
                                onClick = { startEdit(folder) },
                            )
                            HorizontalDivider(Modifier.padding(start = 16.dp))
                        }
                        SuperArrow(
                            title = stringResource(R.string.conversation_folders_new),
                            startAction = {
                                Icon(
                                    imageVector = MiuixIcons.Ok,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            },
                            onClick = { startCreate() },
                        )
                        HorizontalDivider(Modifier.padding(start = 16.dp))
                        SuperArrow(
                            title = stringResource(R.string.conversation_folders_reload),
                            startAction = {
                                Icon(
                                    imageVector = MiuixIcons.Reset,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            },
                            onClick = { uiReloadConversationFoldersIndex(context) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        text = stringResource(R.string.dialog_done),
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                MiuixFolderPage.EDITOR -> {
                    TextField(
                        value = name,
                        onValueChange = { name = it },
                        label = stringResource(R.string.conversation_folders_name),
                        useLabelAsPlaceholder = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    SmallTitle(text = stringResource(R.string.conversation_folders_type))
                    Card(modifier = Modifier.fillMaxWidth()) {
                        folderTypes.forEachIndexed { index, option ->
                            BasicComponent(
                                title = uiConversationFolderTypeLabel(context, option),
                                endActions = {
                                    if (type == option) {
                                        Icon(
                                            imageVector = MiuixIcons.Ok,
                                            contentDescription = null,
                                            tint = MiuixTheme.colorScheme.primary,
                                        )
                                    }
                                },
                                onClick = { type = option },
                            )
                            if (index != folderTypes.lastIndex) {
                                HorizontalDivider(Modifier.padding(start = 16.dp))
                            }
                        }
                    }
                    if (type == ConversationFolderType.MANUAL) {
                        Spacer(Modifier.height(8.dp))
                        SuperArrow(
                            title = stringResource(R.string.conversation_folders_members, members.size),
                            onClick = { page = MiuixFolderPage.PICKER },
                        )
                    }
                    if (type == ConversationFolderType.SQL) {
                        Spacer(Modifier.height(8.dp))
                        TextField(
                            value = selectFields,
                            onValueChange = { selectFields = it },
                            label = stringResource(R.string.conversation_folders_sql_select),
                            useLabelAsPlaceholder = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                        TextField(
                            value = whereClause,
                            onValueChange = { whereClause = it },
                            label = stringResource(R.string.conversation_folders_sql_where),
                            useLabelAsPlaceholder = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                        Text(
                            text = stringResource(R.string.conversation_folders_sql_help),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        text = stringResource(R.string.conversation_folders_save),
                        onClick = {
                            val trimmed = name.trim()
                            if (trimmed.isBlank()) {
                                Toast.makeText(context, R.string.conversation_folders_name_required, Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                            val updated = ConversationFolder(
                                id = editing?.id ?: com.stay.core.ConversationFolderStore.newId(),
                                name = trimmed,
                                members = if (type == ConversationFolderType.MANUAL) members.toList().sorted() else emptyList(),
                                type = type,
                                selectFields = selectFields.trim(),
                                whereClause = whereClause.trim(),
                                pinFlag = editing?.pinFlag ?: 0L,
                            )
                            uiSaveConversationFolder(context, updated)
                            Toast.makeText(context, R.string.conversation_folders_saved, Toast.LENGTH_SHORT).show()
                            page = MiuixFolderPage.LIST
                            refresh()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (editing != null) {
                        TextButton(
                            text = stringResource(R.string.conversation_folders_delete),
                            onClick = { page = MiuixFolderPage.DELETE },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    TextButton(
                        text = stringResource(R.string.fake_location_cancel),
                        onClick = {
                            page = MiuixFolderPage.LIST
                            refresh()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                MiuixFolderPage.PICKER -> {
                    if (pickerLoading) {
                        BasicComponent(title = stringResource(R.string.conversation_folders_loading))
                    } else if (conversations.isEmpty()) {
                        BasicComponent(title = stringResource(R.string.conversation_folders_load_empty))
                        TextButton(
                            text = stringResource(R.string.avatar_retry),
                            onClick = { pickerRequest++ },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            conversations.forEachIndexed { index, (username, display) ->
                                BasicComponent(
                                    title = display,
                                    summary = username,
                                    endActions = {
                                        Switch(
                                            checked = username in members,
                                            onCheckedChange = { checked ->
                                                members = if (checked) members + username else members - username
                                            },
                                        )
                                    },
                                )
                                if (index != conversations.lastIndex) {
                                    HorizontalDivider(Modifier.padding(start = 16.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        text = stringResource(R.string.conversation_folders_confirm),
                        onClick = { page = MiuixFolderPage.EDITOR },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                MiuixFolderPage.DELETE -> {
                    val target = editing
                    if (target != null) {
                        Text(
                            text = stringResource(R.string.conversation_folders_delete_confirm, target.name),
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                        TextButton(
                            text = stringResource(R.string.conversation_folders_delete),
                            onClick = {
                                uiDeleteConversationFolder(context, target.id)
                                Toast.makeText(context, R.string.conversation_folders_deleted, Toast.LENGTH_SHORT).show()
                                editing = null
                                page = MiuixFolderPage.LIST
                                refresh()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            text = stringResource(R.string.fake_location_cancel),
                            onClick = { page = MiuixFolderPage.EDITOR },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
