package com.stay.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stay.R
import com.stay.core.ConversationFolder
import com.stay.core.ConversationFolderType
import com.stay.core.Core
import com.stay.core.Prefs
import com.stay.core.UpdateCenter
import com.stay.core.UpdateCheckResult
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosCardGroupSpacing
import io.github.neoruaa.glasmio.preference.GlasmioListPreference
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.preference.GlasmioPreferenceEntry
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.scaffold.GlasmioPinnedListPage
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioFlingBehavior
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioCard
import io.github.neoruaa.glasmio.ui.GlasmioCardTitle
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import com.stay.core.DownloadRedirectConfig
import com.stay.core.HomeQuickPanelLongPressAction
import org.json.JSONArray
import java.io.File
import java.util.UUID
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
private fun GlasmioSettingSwitch(
    title: String,
    description: String? = null,
    checked: Boolean,
    showTopSeparator: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = GlasmioTheme.colors
    GlasmioPreferenceEntry(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        description = description,
        trailingContent = { GlasmioSwitch(checked = checked, onCheckedChange = onCheckedChange) },
        onClick = { onCheckedChange(!checked) },
        showTopSeparator = showTopSeparator,
    )
}

@Composable
private fun GlasmioField(
    label: String,
    value: String,
    placeholder: String = "",
    onValueChange: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(label, fontSize = 12.sp, color = GlasmioTheme.colors.secondaryContent, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        GlasmioTextField(value = value, onValueChange = onValueChange, placeholder = placeholder)
    }
}

@Composable
private fun GlasmioSliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, fontSize = 14.sp)
            Text(valueText, fontSize = 13.sp, color = GlasmioTheme.colors.secondaryContent)
        }
        GlasmioSlider(value = value, onValueChange = onValueChange, valueRange = range, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
internal fun GlasmioConfigPage(
    key: String,
    onBack: () -> Unit,
    onOpenRoute: (GlasmioRoute) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val spec = remember(key) { allFeatureSpecs().firstOrNull { it.key == key } }
    val title = spec?.let { stringResource(it.titleRes) } ?: when (key) {
        "chat_layout" -> stringResource(R.string.chat_layout_title)
        Prefs.HIDE_CONTACTS_ENABLED, Prefs.HIDE_CONTACTS_MANAGE -> stringResource(R.string.feature_hide_contacts)
        else -> stringResource(R.string.feature_settings_entry)
    }
    when (key) {
        Prefs.MESSAGE_TIME_ENABLED -> GlasmioMessageTimePage(title, onBack)
        Prefs.SWIPE_OPS_ENABLED -> GlasmioSwipeOpsPage(title, onBack)
        Prefs.REDIRECT_DOWNLOAD_PATH_ENABLED -> GlasmioRedirectDownloadPage(title, onBack)
        Prefs.NOTICE_ENABLED -> GlasmioNoticePage(title, onBack)
        Prefs.MOMENTS_DETAILS -> GlasmioMomentsDetailsPage(title, onBack)
        Prefs.BIZ_MESSAGE_LIST -> GlasmioBizMessagePage(title, onBack)
        Prefs.GROUPING_ENABLED -> GlasmioGroupingPage(title, onBack)
        Prefs.MODIFY_FRIENDS_COUNT_ENABLED -> GlasmioModifyFriendsCountPage(title, onBack)
        Prefs.LIQUID_GLASS_ENABLED -> GlasmioLiquidGlassPage(title, onBack)
        Prefs.HOME_QUICK_PANEL_ENABLED -> GlasmioHomeQuickPanelPage(title, onBack)
        Prefs.NOTIFICATION_REPLY_ENABLED -> GlasmioNotificationReplyPage(title, onBack)
        Prefs.CENTER_PROFILE_CARD_ENABLED -> GlasmioCenterProfilePage(title, onBack)
        Prefs.HIDE_ME_TAB_ENABLED -> GlasmioHideMePage(title, onBack)
        Prefs.ROUND_AVATAR_ENABLED -> GlasmioRoundAvatarPage(title, onBack)
        Prefs.FAKE_LOCATION_ENABLED -> GlasmioFakeLocationPage(title, onBack)
        "chat_layout" -> GlasmioChatLayoutPage(title, onBack)
        else -> {
            GlasmioPinnedListPage(title = title, onNavigateBack = onBack) {
                item {
                    GlasmioGroupedList {
                        spec?.let {
                            val checked = prefs.getBoolean(it.key, it.default)
                            GlasmioSettingSwitch(
                                title = stringResource(it.titleRes),
                                description = stringResource(featureDescriptionRes(it)),
                                checked = checked,
                                showTopSeparator = false,
                            ) { next ->
                                prefs.edit().putBoolean(it.key, next).apply()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlasmioMessageTimePage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val stored = prefs.getString(Prefs.MESSAGE_TIME_TEMPLATE, null)
    var template by remember {
        mutableStateOf(if (stored == null || stored == Prefs.LEGACY_MESSAGE_TIME_TEMPLATE) Prefs.DEFAULT_MESSAGE_TIME_TEMPLATE else stored)
    }
    var format by remember { mutableStateOf(prefs.getString(Prefs.MESSAGE_TIME_FORMAT, Prefs.DEFAULT_MESSAGE_TIME_FORMAT) ?: Prefs.DEFAULT_MESSAGE_TIME_FORMAT) }
    var sizeText by remember { mutableStateOf(prefs.getInt(Prefs.MESSAGE_TIME_SIZE, Prefs.DEFAULT_MESSAGE_TIME_SIZE).toString()) }
    var colorLight by remember { mutableStateOf(prefs.getString(Prefs.MESSAGE_TIME_COLOR_LIGHT, Prefs.DEFAULT_MESSAGE_TIME_COLOR) ?: Prefs.DEFAULT_MESSAGE_TIME_COLOR) }
    var colorDark by remember { mutableStateOf(prefs.getString(Prefs.MESSAGE_TIME_COLOR_DARK, Prefs.DEFAULT_MESSAGE_TIME_COLOR) ?: Prefs.DEFAULT_MESSAGE_TIME_COLOR) }
    var centered by remember { mutableStateOf(prefs.getBoolean(Prefs.MESSAGE_TIME_CENTERED, false)) }
    fun save() {
        val size = sizeText.toIntOrNull() ?: Prefs.DEFAULT_MESSAGE_TIME_SIZE
        prefs.edit()
            .putString(Prefs.MESSAGE_TIME_TEMPLATE, template)
            .putString(Prefs.MESSAGE_TIME_FORMAT, format)
            .putInt(Prefs.MESSAGE_TIME_SIZE, size.coerceAtLeast(1))
            .putString(Prefs.MESSAGE_TIME_COLOR_LIGHT, colorLight)
            .putString(Prefs.MESSAGE_TIME_COLOR_DARK, colorDark)
            .putBoolean(Prefs.MESSAGE_TIME_CENTERED, centered)
            .apply()
    }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { GlasmioCardTitle(stringResource(R.string.message_time_template)) }
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(
                    title = { Text(stringResource(R.string.message_time_template)) },
                    showTopSeparator = false,
                    content = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            GlasmioTextField(value = template, onValueChange = { template = it; save() }, placeholder = Prefs.DEFAULT_MESSAGE_TIME_TEMPLATE)
                            Text(stringResource(R.string.message_time_placeholders), fontSize = 12.sp, color = GlasmioTheme.colors.secondaryContent)
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                MESSAGE_TIME_PLACEHOLDERS.forEach { (labelRes, token) ->
                                    GlasmioButton(
                                        onClick = { template += token; save() },
                                        size = GlasmioButtonSize.Small,
                                    ) { Text(stringResource(labelRes), fontSize = 12.sp) }
                                }
                            }
                        }
                    },
                )
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.message_time_format)) }
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(
                    title = { Text(stringResource(R.string.message_time_format)) },
                    showTopSeparator = false,
                    content = {
                        GlasmioTextField(value = format, onValueChange = { format = it; save() }, placeholder = Prefs.DEFAULT_MESSAGE_TIME_FORMAT)
                    },
                )
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.message_time_size)) }
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(
                    title = { Text(stringResource(R.string.message_time_size)) },
                    showTopSeparator = false,
                    content = {
                        GlasmioTextField(value = sizeText, onValueChange = { input -> sizeText = input.filter { it.isDigit() }; save() }, placeholder = "11")
                    },
                )
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.message_time_color_light)) }
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(
                    title = { Text(stringResource(R.string.message_time_color_light)) },
                    showTopSeparator = false,
                    content = { GlasmioTextField(value = colorLight, onValueChange = { colorLight = it; save() }, placeholder = stringResource(R.string.message_time_color_hint)) },
                )
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.message_time_color_dark)) }
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(
                    title = { Text(stringResource(R.string.message_time_color_dark)) },
                    showTopSeparator = false,
                    content = { GlasmioTextField(value = colorDark, onValueChange = { colorDark = it; save() }, placeholder = stringResource(R.string.message_time_color_hint)) },
                )
            }
        }
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(
                    title = stringResource(R.string.message_time_centered),
                    description = stringResource(R.string.message_time_centered_summary),
                    checked = centered,
                    showTopSeparator = false,
                ) { centered = it; save() }
            }
        }
    }
}

@Composable
private fun GlasmioMomentsDetailsPage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var textFormat by remember { mutableStateOf(Prefs.momentsDetailsText()) }
    var timeFormat by remember { mutableStateOf(Prefs.momentsDetailsTime()) }
    var hideGroup by remember { mutableStateOf(prefs.getBoolean(Prefs.MOMENTS_DETAILS_HIDE_GROUP, false)) }
    val lightColors = remember {
        mutableStateMapOf<String, String>().apply {
            MOMENTS_DETAILS_COLOR_FIELDS.forEach { (key, _) ->
                put(key, Prefs.momentsDetailsColor(key, false).orEmpty())
            }
        }
    }
    val darkColors = remember {
        mutableStateMapOf<String, String>().apply {
            MOMENTS_DETAILS_COLOR_FIELDS.forEach { (key, _) ->
                put(key, Prefs.momentsDetailsColor(key, true).orEmpty())
            }
        }
    }
    var editingTarget by remember { mutableStateOf<MomentColorTarget?>(null) }
    var editingDraft by remember { mutableStateOf("") }
    fun save() {
        val editor = prefs.edit()
            .putString(Prefs.MOMENTS_DETAILS_TEXT, textFormat)
            .putString(Prefs.MOMENTS_DETAILS_TIME, timeFormat)
            .putBoolean(Prefs.MOMENTS_DETAILS_HIDE_GROUP, hideGroup)
        MOMENTS_DETAILS_COLOR_FIELDS.forEach { (key, _) ->
            editor.putString(Prefs.momentsDetailsColorKey(key, false), lightColors[key].orEmpty())
            editor.putString(Prefs.momentsDetailsColorKey(key, true), darkColors[key].orEmpty())
        }
        editor.apply()
    }
    fun applyColor(target: MomentColorTarget, value: String) {
        if (target.dark) darkColors[target.key] = value else lightColors[target.key] = value
        save()
    }
    val target = editingTarget
    if (target != null) {
        val labelRes = MOMENTS_DETAILS_COLOR_FIELDS.firstOrNull { it.first == target.key }?.second
        val pickerTitle = (labelRes?.let { stringResource(it) }.orEmpty()) + " · " +
            stringResource(if (target.dark) R.string.moments_details_color_dark else R.string.moments_details_color_light)
        GlasmioAlertDialog(
            onDismissRequest = { editingTarget = null },
            title = pickerTitle,
            buttons = listOf(
                GlasmioAlertButtonSpec(
                    stringResource(R.string.message_time_cancel),
                    { editingTarget = null },
                    role = GlasmioAlertButtonRole.Cancel,
                ),
                GlasmioAlertButtonSpec(
                    stringResource(R.string.message_time_save),
                    {
                        applyColor(target, editingDraft.trim())
                        editingTarget = null
                    },
                ),
            ),
            content = {
                MomentColorSwatchGrid(
                    selected = editingDraft,
                    outline = GlasmioTheme.colors.secondaryContent.copy(alpha = 0.35f),
                    accent = GlasmioTheme.colors.accent,
                    onPick = { picked ->
                        applyColor(target, picked)
                        editingTarget = null
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Spacer(Modifier.height(8.dp))
                GlasmioButton(
                    onClick = {
                        applyColor(target, "")
                        editingTarget = null
                    },
                    size = GlasmioButtonSize.Small,
                ) { Text(stringResource(R.string.moments_details_color_default), fontSize = 12.sp) }
                Spacer(Modifier.height(8.dp))
                GlasmioTextField(
                    value = editingDraft,
                    onValueChange = { editingDraft = it },
                    placeholder = stringResource(R.string.moments_details_color_custom),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.moments_details_color_hint),
                    fontSize = 12.sp,
                    color = GlasmioTheme.colors.secondaryContent,
                )
            },
        )
    }
    GlasmioPinnedListPage(
        title = title,
        onNavigateBack = onBack,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { GlasmioCardTitle(stringResource(R.string.moments_details_text)) }
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(
                    title = { Text(stringResource(R.string.moments_details_text)) },
                    showTopSeparator = false,
                    content = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            GlasmioTextField(
                                value = textFormat,
                                onValueChange = { textFormat = it; save() },
                                placeholder = Prefs.DEFAULT_MOMENTS_DETAILS_TEXT,
                            )
                            Text(
                                stringResource(R.string.moments_details_placeholders),
                                fontSize = 12.sp,
                                color = GlasmioTheme.colors.secondaryContent,
                            )
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                MOMENTS_DETAILS_PLACEHOLDERS.forEach { (_, token) ->
                                    GlasmioButton(
                                        onClick = { textFormat += token; save() },
                                        size = GlasmioButtonSize.Small,
                                    ) { Text(token, fontSize = 12.sp) }
                                }
                            }
                        }
                    },
                )
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.moments_details_time)) }
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(
                    title = { Text(stringResource(R.string.moments_details_time)) },
                    showTopSeparator = false,
                    content = {
                        GlasmioTextField(
                            value = timeFormat,
                            onValueChange = { timeFormat = it; save() },
                            placeholder = Prefs.DEFAULT_MOMENTS_DETAILS_TIME,
                        )
                    },
                )
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.moments_details_colors)) }
        item {
            GlasmioGroupedList {
                MOMENTS_DETAILS_COLOR_FIELDS.forEachIndexed { index, (key, labelRes) ->
                    val label = stringResource(labelRes)
                    val lightValue = lightColors[key].orEmpty()
                    val darkValue = darkColors[key].orEmpty()
                    GlasmioListRow(
                        title = label + " · " + stringResource(R.string.moments_details_color_light),
                        subtitle = lightValue.ifBlank { stringResource(R.string.moments_details_color_default_value) },
                        leading = {
                            MomentColorPreview(
                                value = lightValue,
                                outline = GlasmioTheme.colors.secondaryContent.copy(alpha = 0.35f),
                            )
                        },
                        showTopSeparator = index != 0,
                        onClick = {
                            editingDraft = lightValue
                            editingTarget = MomentColorTarget(key, false)
                        },
                    )
                    GlasmioListRow(
                        title = label + " · " + stringResource(R.string.moments_details_color_dark),
                        subtitle = darkValue.ifBlank { stringResource(R.string.moments_details_color_default_value) },
                        leading = {
                            MomentColorPreview(
                                value = darkValue,
                                outline = GlasmioTheme.colors.secondaryContent.copy(alpha = 0.35f),
                            )
                        },
                        showTopSeparator = true,
                        onClick = {
                            editingDraft = darkValue
                            editingTarget = MomentColorTarget(key, true)
                        },
                    )
                }
            }
        }
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(
                    title = stringResource(R.string.moments_details_hide_group),
                    description = stringResource(R.string.moments_details_hide_group_summary),
                    checked = hideGroup,
                    showTopSeparator = false,
                ) { hideGroup = it; save() }
            }
        }
    }
}

@Composable
private fun GlasmioBizMessagePage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var enabled by remember { mutableStateOf(prefs.getBoolean(Prefs.BIZ_MESSAGE_LIST, false)) }
    GlasmioPinnedListPage(
        title = title,
        onNavigateBack = onBack,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(
                    title = stringResource(R.string.feature_biz_message_list),
                    description = stringResource(R.string.desc_biz_message_list),
                    checked = enabled,
                    showTopSeparator = false,
                ) {
                    enabled = it
                    prefs.edit().putBoolean(Prefs.BIZ_MESSAGE_LIST, it).apply()
                }
            }
        }
    }
}

@Composable
private fun GlasmioSwipeOpsPage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var repeat by remember { mutableStateOf(prefs.getBoolean(Prefs.SWIPE_OPS_REPEAT, true)) }
    var sticker by remember { mutableStateOf(prefs.getBoolean(Prefs.SWIPE_OPS_STICKER, true)) }
    var image by remember { mutableStateOf(prefs.getBoolean(Prefs.SWIPE_OPS_IMAGE, true)) }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack) {
        item {
            Text(
                stringResource(R.string.swipe_ops_usage),
                fontSize = 13.sp,
                color = GlasmioTheme.colors.secondaryContent,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(stringResource(R.string.swipe_ops_repeat), checked = repeat, showTopSeparator = false) {
                    repeat = it; prefs.edit().putBoolean(Prefs.SWIPE_OPS_REPEAT, it).apply()
                }
                GlasmioSettingSwitch(stringResource(R.string.swipe_ops_sticker), checked = sticker) {
                    sticker = it; prefs.edit().putBoolean(Prefs.SWIPE_OPS_STICKER, it).apply()
                }
                GlasmioSettingSwitch(stringResource(R.string.swipe_ops_image), checked = image) {
                    image = it; prefs.edit().putBoolean(Prefs.SWIPE_OPS_IMAGE, it).apply()
                }
            }
        }
    }
}

@Composable
private fun GlasmioRedirectDownloadPage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val stored = prefs.getString(Prefs.REDIRECT_DOWNLOAD_PATH_SAVE_DIR, null).orEmpty()
    var pathInput by remember { mutableStateOf(if (stored.isBlank()) DownloadRedirectConfig.defaultDir() else stored) }
    val normalized = DownloadRedirectConfig.normalize(pathInput)
    val dir = File(normalized)
    val statusRes = when {
        dir.isDirectory -> R.string.redirect_download_path_exists
        dir.exists() -> R.string.redirect_download_path_not_directory
        else -> R.string.redirect_download_path_will_create
    }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(
                    title = { Text(stringResource(R.string.redirect_download_path_save_directory)) },
                    description = normalized,
                    showTopSeparator = false,
                    content = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            GlasmioTextField(value = pathInput, onValueChange = { pathInput = it }, placeholder = DownloadRedirectConfig.defaultDir())
                            Text(stringResource(statusRes), fontSize = 12.sp, color = GlasmioTheme.colors.secondaryContent)
                            Text(stringResource(R.string.redirect_download_path_default_hint, DownloadRedirectConfig.defaultDir()), fontSize = 12.sp, color = GlasmioTheme.colors.secondaryContent)
                        }
                    },
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlasmioButton(
                    onClick = {
                        val saveDir = DownloadRedirectConfig.normalize(pathInput)
                        prefs.edit().putString(Prefs.REDIRECT_DOWNLOAD_PATH_SAVE_DIR, saveDir).apply()
                        runCatching { File(saveDir).mkdirs() }
                        Toast.makeText(context, R.string.redirect_download_path_saved, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.message_time_save)) }
                GlasmioButton(
                    onClick = {
                        val def = DownloadRedirectConfig.defaultDir()
                        pathInput = def
                        prefs.edit().putString(Prefs.REDIRECT_DOWNLOAD_PATH_SAVE_DIR, def).apply()
                        runCatching { File(def).mkdirs() }
                        Toast.makeText(context, R.string.redirect_download_path_restored, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.redirect_download_path_restore_default)) }
            }
        }
    }
}

@Composable
private fun GlasmioNotificationReplyPage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var enabled by remember { mutableStateOf(prefs.getBoolean(Prefs.NOTIFICATION_REPLY_ENABLED, false)) }
    var closeOnSend by remember { mutableStateOf(prefs.getBoolean(Prefs.NOTIFICATION_REPLY_CLOSE_ON_SEND, true)) }
    var markRead by remember { mutableStateOf(prefs.getBoolean(Prefs.NOTIFICATION_REPLY_MARK_READ, true)) }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(
                    title = stringResource(R.string.feature_notification_reply),
                    description = stringResource(R.string.desc_notification_reply),
                    checked = enabled,
                    showTopSeparator = false,
                ) {
                    enabled = it
                    prefs.edit().putBoolean(Prefs.NOTIFICATION_REPLY_ENABLED, it).apply()
                }
            }
        }
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(
                    title = stringResource(R.string.notification_reply_close_on_send),
                    description = stringResource(R.string.notification_reply_close_on_send_summary),
                    checked = closeOnSend,
                    showTopSeparator = false,
                ) {
                    closeOnSend = it
                    prefs.edit().putBoolean(Prefs.NOTIFICATION_REPLY_CLOSE_ON_SEND, it).apply()
                }
                GlasmioSettingSwitch(
                    title = stringResource(R.string.notification_reply_mark_read),
                    description = stringResource(R.string.notification_reply_mark_read_summary),
                    checked = markRead,
                ) {
                    markRead = it
                    prefs.edit().putBoolean(Prefs.NOTIFICATION_REPLY_MARK_READ, it).apply()
                }
            }
        }
    }
}

@Composable
private fun GlasmioNoticePage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var label by remember { mutableStateOf(prefs.getString(Prefs.NOTICE_LABEL, "").orEmpty()) }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(
                    title = { Text(stringResource(R.string.notice_custom_label)) },
                    description = stringResource(R.string.notice_custom_label_hint, Prefs.DEFAULT_LABEL),
                    showTopSeparator = false,
                    content = { GlasmioTextField(value = label, onValueChange = { label = it }, placeholder = Prefs.DEFAULT_LABEL) },
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlasmioButton(
                    onClick = {
                        prefs.edit().putString(Prefs.NOTICE_LABEL, label.trim()).apply()
                        Toast.makeText(context, R.string.conversation_folders_saved, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.message_time_save)) }
                GlasmioButton(
                    onClick = { label = "" },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.notice_restore_default)) }
            }
        }
    }
}

@Composable
private fun GlasmioGroupingPage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var showUnread by remember { mutableStateOf(prefs.getBoolean(Prefs.GROUP_SHOW_UNREAD, false)) }
    var includeOfficial by remember { mutableStateOf(prefs.getBoolean(Prefs.GROUP_INCLUDE_OFFICIAL_UNREAD, false)) }
    var allLabel by remember { mutableStateOf(prefs.getString(Prefs.GROUP_ALL_LABEL, "").orEmpty()) }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(stringResource(R.string.feature_group_unread), checked = showUnread, showTopSeparator = false) {
                    showUnread = it; prefs.edit().putBoolean(Prefs.GROUP_SHOW_UNREAD, it).apply()
                }
                GlasmioSettingSwitch(stringResource(R.string.feature_group_official), checked = includeOfficial) {
                    includeOfficial = it; prefs.edit().putBoolean(Prefs.GROUP_INCLUDE_OFFICIAL_UNREAD, it).apply()
                }
                GlasmioPreferenceEntry(
                    title = { Text(stringResource(R.string.group_all_label_title)) },
                    description = stringResource(R.string.group_all_label_summary),
                    content = {
                        GlasmioTextField(
                            value = allLabel,
                            onValueChange = { allLabel = it; prefs.edit().putString(Prefs.GROUP_ALL_LABEL, it).apply() },
                            placeholder = stringResource(R.string.group_all_label_hint),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun GlasmioModifyFriendsCountPage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var countText by remember { mutableStateOf(prefs.getInt(Prefs.MODIFY_FRIENDS_COUNT, Prefs.DEFAULT_MODIFY_FRIENDS_COUNT).toString()) }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack) {
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(
                    title = { Text(stringResource(R.string.modify_friends_count_hint)) },
                    showTopSeparator = false,
                    content = { GlasmioTextField(value = countText, onValueChange = { countText = it.filter { c -> c.isDigit() }.take(7) }) },
                )
            }
        }
        item {
            GlasmioButton(
                onClick = {
                    val value = countText.toIntOrNull() ?: 0
                    prefs.edit().putInt(Prefs.MODIFY_FRIENDS_COUNT, value.coerceIn(0, 9_999_999)).apply()
                    Toast.makeText(context, R.string.conversation_folders_saved, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) { Text(stringResource(R.string.message_time_save)) }
        }
    }
}

@Composable
private fun GlasmioRoundAvatarPage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var enabled by remember { mutableStateOf(prefs.getBoolean(Prefs.ROUND_AVATAR_ENABLED, false)) }
    var radius by remember { mutableStateOf(prefs.getFloat(Prefs.ROUND_AVATAR_RADIUS, Prefs.DEFAULT_ROUND_AVATAR_RADIUS).coerceIn(0.1f, 0.5f)) }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(
                    title = stringResource(R.string.round_avatar_enabled),
                    description = stringResource(R.string.round_avatar_enabled_summary),
                    checked = enabled,
                    showTopSeparator = false,
                ) { enabled = it; prefs.edit().putBoolean(Prefs.ROUND_AVATAR_ENABLED, it).apply() }
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.round_avatar_radius_section)) }
        item {
            GlasmioCard(Modifier.fillMaxWidth()) {
                GlasmioSliderRow(
                    title = stringResource(R.string.round_avatar_radius),
                    valueText = formatGlassPercent(radius),
                    value = radius,
                    range = 0.1f..0.5f,
                ) { radius = it; prefs.edit().putFloat(Prefs.ROUND_AVATAR_RADIUS, it).apply() }
            }
        }
    }
}

@Composable
private fun GlasmioHideMePage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var moments by remember { mutableStateOf(prefs.getBoolean(Prefs.HIDE_ME_MOMENTS, false)) }
    var finder by remember { mutableStateOf(prefs.getBoolean(Prefs.HIDE_ME_FINDER, false)) }
    var cards by remember { mutableStateOf(prefs.getBoolean(Prefs.HIDE_ME_CARDS, false)) }
    var emoji by remember { mutableStateOf(prefs.getBoolean(Prefs.HIDE_ME_EMOJI, false)) }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack) {
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch("朋友圈", checked = moments, showTopSeparator = false) { moments = it; prefs.edit().putBoolean(Prefs.HIDE_ME_MOMENTS, it).apply() }
                GlasmioSettingSwitch("视频号", checked = finder) { finder = it; prefs.edit().putBoolean(Prefs.HIDE_ME_FINDER, it).apply() }
                GlasmioSettingSwitch("卡包", checked = cards) { cards = it; prefs.edit().putBoolean(Prefs.HIDE_ME_CARDS, it).apply() }
                GlasmioSettingSwitch("表情", checked = emoji) { emoji = it; prefs.edit().putBoolean(Prefs.HIDE_ME_EMOJI, it).apply() }
            }
        }
    }
}

@Composable
private fun GlasmioHomeQuickPanelPage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var settings by remember { mutableStateOf(loadHomeQuickPanelSettings(prefs)) }
    fun save(next: HomeQuickPanelSettings) {
        settings = next
        saveHomeQuickPanelSettings(prefs, next)
    }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(
                    title = stringResource(R.string.feature_home_quick_panel),
                    description = stringResource(R.string.home_quick_panel_summary),
                    checked = settings.enabled,
                    showTopSeparator = false,
                ) { save(settings.copy(enabled = it)) }
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.home_quick_panel_section_cards)) }
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(stringResource(R.string.home_quick_panel_card_time), stringResource(R.string.home_quick_panel_card_time_summary), settings.cardTime, false) { save(settings.copy(cardTime = it)) }
                GlasmioSettingSwitch(stringResource(R.string.home_quick_panel_card_wallet), stringResource(R.string.home_quick_panel_card_wallet_summary), settings.cardWallet) { save(settings.copy(cardWallet = it)) }
                GlasmioSettingSwitch(stringResource(R.string.home_quick_panel_card_hitokoto), stringResource(R.string.home_quick_panel_card_hitokoto_summary), settings.cardHitokoto) { save(settings.copy(cardHitokoto = it)) }
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.home_quick_panel_section_actions)) }
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(stringResource(R.string.home_quick_panel_act_mark_read), checked = settings.actMarkRead, showTopSeparator = false) { save(settings.copy(actMarkRead = it)) }
                GlasmioSettingSwitch(stringResource(R.string.home_quick_panel_act_scan), checked = settings.actScan) { save(settings.copy(actScan = it)) }
                GlasmioSettingSwitch(stringResource(R.string.home_quick_panel_act_pay), checked = settings.actPay) { save(settings.copy(actPay = it)) }
                GlasmioSettingSwitch(stringResource(R.string.home_quick_panel_act_add_friend), checked = settings.actAddFriend) { save(settings.copy(actAddFriend = it)) }
                GlasmioSettingSwitch(stringResource(R.string.home_quick_panel_act_moments), checked = settings.actMoments) { save(settings.copy(actMoments = it)) }
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.home_quick_panel_section_gestures)) }
        item {
            GlasmioCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.home_quick_panel_long_press_action), fontSize = 14.sp)
                    Text(
                        stringResource(R.string.home_quick_panel_long_press_action_summary),
                        fontSize = 12.sp,
                        color = GlasmioTheme.colors.secondaryContent,
                    )
                    GlasmioSegmentedControl(
                        items = listOf(
                            HomeQuickPanelLongPressAction.OPEN_FOLDED to homeQuickPanelLongPressActionShortLabel(HomeQuickPanelLongPressAction.OPEN_FOLDED),
                            HomeQuickPanelLongPressAction.TOGGLE_PINNED to homeQuickPanelLongPressActionShortLabel(HomeQuickPanelLongPressAction.TOGGLE_PINNED),
                            HomeQuickPanelLongPressAction.NONE to homeQuickPanelLongPressActionShortLabel(HomeQuickPanelLongPressAction.NONE),
                        ),
                        selected = settings.longPressAction,
                        onSelected = { save(settings.copy(longPressAction = it)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        homeQuickPanelLongPressActionSummary(settings.longPressAction),
                        fontSize = 12.sp,
                        color = GlasmioTheme.colors.secondaryContent,
                    )
                }
            }
        }
    }
}

@Composable
private fun GlasmioLiquidGlassPage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var settings by remember { mutableStateOf(loadLiquidGlassSettings(prefs)) }
    fun save(next: LiquidGlassSettings) {
        settings = next
        saveLiquidGlassSettings(prefs, next)
    }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(stringResource(R.string.feature_liquid_glass), stringResource(R.string.desc_liquid_glass), true, false) { next ->
                    save(settings)
                    prefs.edit().putBoolean(Prefs.LIQUID_GLASS_ENABLED, next).apply()
                }
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.glass_section_basic)) }
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(stringResource(R.string.glass_solid_bar), stringResource(R.string.glass_solid_bar_summary), settings.solidBar, false) { save(settings.copy(solidBar = it)) }
                GlasmioSettingSwitch(stringResource(R.string.glass_outline), stringResource(R.string.glass_outline_summary), settings.outline) { save(settings.copy(outline = it)) }
                GlasmioSettingSwitch(stringResource(R.string.glass_classic_navigation), stringResource(R.string.glass_classic_navigation_summary), settings.classicNavigation) { save(settings.copy(classicNavigation = it)) }
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.glass_section_appearance)) }
        item {
            GlasmioCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.glass_theme_mode), fontSize = 14.sp)
                    GlasmioSegmentedControl(
                        items = listOf(
                            LiquidGlassSettings.THEME_SYSTEM to stringResource(R.string.glass_theme_system),
                            LiquidGlassSettings.THEME_LIGHT to stringResource(R.string.glass_theme_light),
                            LiquidGlassSettings.THEME_DARK to stringResource(R.string.glass_theme_dark),
                        ),
                        selected = settings.themeMode,
                        onSelected = { save(settings.copy(themeMode = it)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(stringResource(R.string.glass_icon_only), stringResource(R.string.glass_icon_only_summary), settings.iconOnly, false) { save(settings.copy(iconOnly = it)) }
                GlasmioSettingSwitch(stringResource(R.string.glass_selected_accent), stringResource(R.string.glass_selected_accent_summary), settings.selectedAccent) { save(settings.copy(selectedAccent = it)) }
                GlasmioSettingSwitch(stringResource(R.string.glass_wechat_rebuild_menu), stringResource(R.string.glass_wechat_rebuild_menu_summary), settings.wechatRebuildMenu) { save(settings.copy(wechatRebuildMenu = it)) }
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.glass_section_size)) }
        item {
            GlasmioCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    GlasmioSliderRow(stringResource(R.string.glass_tab_width), formatGlassInt(settings.tabWidth), settings.tabWidth, 64f..92f) { save(settings.copy(tabWidth = it)) }
                    GlasmioSliderRow(stringResource(R.string.glass_bottom_padding), formatGlassInt(settings.bottomPadding), settings.bottomPadding, 4f..28f) { save(settings.copy(bottomPadding = it)) }
                    GlasmioSliderRow(stringResource(R.string.glass_blur_radius), formatGlassDecimal(settings.blurRadius), settings.blurRadius, 0f..16f) { save(settings.copy(blurRadius = it)) }
                    GlasmioSliderRow(stringResource(R.string.glass_bar_height), formatGlassInt(settings.barHeight), settings.barHeight, 56f..64f) { save(settings.copy(barHeight = it)) }
                    GlasmioSliderRow(stringResource(R.string.glass_icon_scale), formatGlassPercent(settings.iconScale), settings.iconScale, 0.8f..1.2f) { save(settings.copy(iconScale = it)) }
                    GlasmioSliderRow(stringResource(R.string.glass_text_size), formatGlassSp(settings.textSize), settings.textSize, 9f..14f) { save(settings.copy(textSize = it)) }
                }
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.glass_section_effect)) }
        item {
            GlasmioCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    GlasmioSliderRow(stringResource(R.string.glass_dark_highlight), formatGlassPercent(settings.darkHighlightStrength), settings.darkHighlightStrength, 0f..1f) { save(settings.copy(darkHighlightStrength = it)) }
                    GlasmioSliderRow(stringResource(R.string.glass_full_bar_side_margin), formatGlassPercent(settings.fullBarSideMarginPercent), settings.fullBarSideMarginPercent, 50f..200f) { save(settings.copy(fullBarSideMarginPercent = it)) }
                    GlasmioSliderRow(stringResource(R.string.glass_bottom_bar_margin), formatGlassPercent(settings.bottomBarMarginPercent), settings.bottomBarMarginPercent, 50f..200f) { save(settings.copy(bottomBarMarginPercent = it)) }
                }
            }
        }
    }
}

@Composable
private fun GlasmioCenterProfilePage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var showName by remember { mutableStateOf(prefs.getBoolean(Prefs.CENTER_PROFILE_SHOW_NAME, true)) }
    var showAlias by remember { mutableStateOf(prefs.getBoolean(Prefs.CENTER_PROFILE_SHOW_ALIAS, true)) }
    var showSignature by remember { mutableStateOf(prefs.getBoolean(Prefs.CENTER_PROFILE_SHOW_SIGNATURE, true)) }
    var nameText by remember { mutableStateOf(prefs.getString(Prefs.CENTER_PROFILE_NAME_TEXT, "").orEmpty()) }
    var aliasText by remember { mutableStateOf(prefs.getString(Prefs.CENTER_PROFILE_ALIAS_TEXT, "").orEmpty()) }
    var signatureText by remember { mutableStateOf(prefs.getString(Prefs.CENTER_PROFILE_SIGNATURE_TEXT, "").orEmpty()) }
    var avatarTopMargin by remember { mutableStateOf(prefs.getInt(Prefs.CENTER_PROFILE_AVATAR_TOP_MARGIN, Prefs.DEFAULT_PROFILE_AVATAR_TOP_MARGIN).toString()) }
    var avatarSize by remember { mutableStateOf(prefs.getInt(Prefs.CENTER_PROFILE_AVATAR_SIZE, Prefs.DEFAULT_PROFILE_AVATAR_SIZE).toString()) }
    var nameTopMargin by remember { mutableStateOf(prefs.getInt(Prefs.CENTER_PROFILE_NAME_TOP_MARGIN, Prefs.DEFAULT_PROFILE_NAME_TOP_MARGIN).toString()) }
    var aliasTopMargin by remember { mutableStateOf(prefs.getInt(Prefs.CENTER_PROFILE_ALIAS_TOP_MARGIN, Prefs.DEFAULT_PROFILE_ALIAS_TOP_MARGIN).toString()) }
    var signatureTopMargin by remember { mutableStateOf(prefs.getInt(Prefs.CENTER_PROFILE_SIGNATURE_TOP_MARGIN, Prefs.DEFAULT_PROFILE_SIGNATURE_TOP_MARGIN).toString()) }
    var lightBg by remember { mutableStateOf(prefs.getString(Prefs.CENTER_PROFILE_LIGHT_BG, Prefs.DEFAULT_PROFILE_LIGHT_BG) ?: Prefs.DEFAULT_PROFILE_LIGHT_BG) }
    var darkBg by remember { mutableStateOf(prefs.getString(Prefs.CENTER_PROFILE_DARK_BG, Prefs.DEFAULT_PROFILE_DARK_BG) ?: Prefs.DEFAULT_PROFILE_DARK_BG) }
    fun save() {
        val avatarTop = avatarTopMargin.toIntOrNull() ?: Prefs.DEFAULT_PROFILE_AVATAR_TOP_MARGIN
        val avatar = (avatarSize.toIntOrNull() ?: Prefs.DEFAULT_PROFILE_AVATAR_SIZE).coerceAtLeast(1)
        val nameTop = nameTopMargin.toIntOrNull() ?: Prefs.DEFAULT_PROFILE_NAME_TOP_MARGIN
        val aliasTop = aliasTopMargin.toIntOrNull() ?: Prefs.DEFAULT_PROFILE_ALIAS_TOP_MARGIN
        val signatureTop = signatureTopMargin.toIntOrNull() ?: Prefs.DEFAULT_PROFILE_SIGNATURE_TOP_MARGIN
        val validLight = lightBg.trim().takeIf { runCatching { android.graphics.Color.parseColor(it) }.isSuccess } ?: Prefs.DEFAULT_PROFILE_LIGHT_BG
        val validDark = darkBg.trim().takeIf { runCatching { android.graphics.Color.parseColor(it) }.isSuccess } ?: Prefs.DEFAULT_PROFILE_DARK_BG
        prefs.edit()
            .putBoolean(Prefs.CENTER_PROFILE_SHOW_NAME, showName)
            .putBoolean(Prefs.CENTER_PROFILE_SHOW_ALIAS, showAlias)
            .putBoolean(Prefs.CENTER_PROFILE_SHOW_SIGNATURE, showSignature)
            .putString(Prefs.CENTER_PROFILE_NAME_TEXT, nameText.trim())
            .putString(Prefs.CENTER_PROFILE_ALIAS_TEXT, aliasText.trim())
            .putString(Prefs.CENTER_PROFILE_SIGNATURE_TEXT, signatureText.trim())
            .putInt(Prefs.CENTER_PROFILE_AVATAR_TOP_MARGIN, avatarTop.coerceIn(0, 200))
            .putInt(Prefs.CENTER_PROFILE_AVATAR_SIZE, avatar.coerceIn(1, 200))
            .putInt(Prefs.CENTER_PROFILE_NAME_TOP_MARGIN, nameTop.coerceIn(0, 200))
            .putInt(Prefs.CENTER_PROFILE_ALIAS_TOP_MARGIN, aliasTop.coerceIn(0, 200))
            .putInt(Prefs.CENTER_PROFILE_SIGNATURE_TOP_MARGIN, signatureTop.coerceIn(0, 200))
            .putString(Prefs.CENTER_PROFILE_LIGHT_BG, validLight)
            .putString(Prefs.CENTER_PROFILE_DARK_BG, validDark)
            .apply()
    }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { GlasmioCardTitle(stringResource(R.string.center_profile_visibility)) }
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(stringResource(R.string.center_profile_show_name), checked = showName, showTopSeparator = false) { showName = it; save() }
                GlasmioSettingSwitch(stringResource(R.string.center_profile_show_alias), checked = showAlias) { showAlias = it; save() }
                GlasmioSettingSwitch(stringResource(R.string.center_profile_show_signature), checked = showSignature) { showSignature = it; save() }
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.center_profile_replacements)) }
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(title = { Text(stringResource(R.string.center_profile_custom_name)) }, showTopSeparator = false, content = { GlasmioTextField(value = nameText, onValueChange = { nameText = it; save() }) })
                GlasmioPreferenceEntry(title = { Text(stringResource(R.string.center_profile_custom_alias)) }, content = { GlasmioTextField(value = aliasText, onValueChange = { aliasText = it; save() }) })
                GlasmioPreferenceEntry(title = { Text(stringResource(R.string.center_profile_custom_signature)) }, content = { GlasmioTextField(value = signatureText, onValueChange = { signatureText = it; save() }) })
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.center_profile_layout)) }
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(title = { Text("头像顶部距离") }, showTopSeparator = false, content = { GlasmioTextField(value = avatarTopMargin, onValueChange = { avatarTopMargin = it.filter(Char::isDigit); save() }) })
                GlasmioPreferenceEntry(title = { Text("头像大小") }, content = { GlasmioTextField(value = avatarSize, onValueChange = { avatarSize = it.filter(Char::isDigit); save() }) })
                GlasmioPreferenceEntry(title = { Text("昵称顶部距离") }, content = { GlasmioTextField(value = nameTopMargin, onValueChange = { nameTopMargin = it.filter(Char::isDigit); save() }) })
                GlasmioPreferenceEntry(title = { Text("微信号顶部距离") }, content = { GlasmioTextField(value = aliasTopMargin, onValueChange = { aliasTopMargin = it.filter(Char::isDigit); save() }) })
                GlasmioPreferenceEntry(title = { Text("个性签名顶部距离") }, content = { GlasmioTextField(value = signatureTopMargin, onValueChange = { signatureTopMargin = it.filter(Char::isDigit); save() }) })
                GlasmioPreferenceEntry(title = { Text("浅色背景") }, content = { GlasmioTextField(value = lightBg, onValueChange = { lightBg = it; save() }, placeholder = Prefs.DEFAULT_PROFILE_LIGHT_BG) })
                GlasmioPreferenceEntry(title = { Text("深色背景") }, content = { GlasmioTextField(value = darkBg, onValueChange = { darkBg = it; save() }, placeholder = Prefs.DEFAULT_PROFILE_DARK_BG) })
            }
        }
    }
}

@Composable
private fun GlasmioFakeLocationPage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var settings by remember { mutableStateOf(loadFakeLocationSettings(prefs)) }
    var latText by remember { mutableStateOf(formatFakeCoordinate(settings.latitude)) }
    var lngText by remember { mutableStateOf(formatFakeCoordinate(settings.longitude)) }
    var radiusText by remember { mutableStateOf(settings.randomRadiusM.toString()) }
    var intervalText by remember { mutableStateOf(settings.randomIntervalSec.toString()) }
    var showOsm by remember { mutableStateOf(false) }
    fun save(next: FakeLocationSettings) {
        settings = next
        saveFakeLocationSettings(prefs, next)
    }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(
                    title = stringResource(R.string.fake_location_enabled),
                    description = stringResource(R.string.fake_location_enabled_summary),
                    checked = settings.enabled,
                    showTopSeparator = false,
                ) { save(settings.copy(enabled = it)) }
            }
        }
        item { GlasmioCardTitle(stringResource(R.string.fake_location_current)) }
        item {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(title = { Text(stringResource(R.string.fake_location_latitude)) }, showTopSeparator = false, content = { GlasmioTextField(value = latText, onValueChange = { latText = it }) })
                GlasmioPreferenceEntry(title = { Text(stringResource(R.string.fake_location_longitude)) }, content = { GlasmioTextField(value = lngText, onValueChange = { lngText = it }) })
            }
        }
        item {
            GlasmioButton(
                onClick = {
                    val pair = parseFakeCoordinatePair(latText, lngText)
                    if (pair == null) {
                        Toast.makeText(context, R.string.fake_location_invalid, Toast.LENGTH_SHORT).show()
                    } else {
                        save(settings.copy(latitude = pair.first, longitude = pair.second, enabled = true))
                        Toast.makeText(context, R.string.conversation_folders_saved, Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) { Text(stringResource(R.string.fake_location_apply)) }
        }
        item { GlasmioCardTitle(stringResource(R.string.fake_location_random_title)) }
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(
                    title = stringResource(R.string.fake_location_random_enabled),
                    description = stringResource(R.string.fake_location_random_enabled_summary),
                    checked = settings.randomEnabled,
                    showTopSeparator = false,
                ) { next ->
                    save(settings.copy(randomEnabled = next, enabled = if (next) true else settings.enabled))
                }
                GlasmioPreferenceEntry(title = { Text(stringResource(R.string.fake_location_random_radius)) }, content = { GlasmioTextField(value = radiusText, onValueChange = { radiusText = it.filter(Char::isDigit) }) })
                GlasmioPreferenceEntry(title = { Text(stringResource(R.string.fake_location_random_interval)) }, content = { GlasmioTextField(value = intervalText, onValueChange = { intervalText = it.filter(Char::isDigit) }) })
            }
        }
        item {
            GlasmioButton(
                onClick = {
                    val radius = (radiusText.toIntOrNull() ?: 100).coerceIn(10, 10000)
                    val interval = (intervalText.toIntOrNull() ?: 30).coerceIn(1, 600)
                    save(settings.copy(randomRadiusM = radius, randomIntervalSec = interval))
                    Toast.makeText(context, R.string.conversation_folders_saved, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) { Text(stringResource(R.string.message_time_save)) }
        }
        item { GlasmioCardTitle(stringResource(R.string.fake_location_pick_title)) }
        item {
            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.fake_location_pick_wechat),
                    subtitle = stringResource(R.string.fake_location_wechat_summary),
                    showTopSeparator = false,
                    onClick = { uiLaunchWechatLocationPicker(context) },
                )
                GlasmioListRow(
                    title = stringResource(R.string.fake_location_pick_osm),
                    subtitle = stringResource(R.string.fake_location_osm_summary),
                    onClick = { showOsm = true },
                )
            }
        }
    }
    if (showOsm) {
        FakeLocationOsmPickerDialog(
            initialLatitude = settings.latitude.toDouble(),
            initialLongitude = settings.longitude.toDouble(),
            onDismiss = { showOsm = false },
            onLocationSelected = { lat, lng ->
                showOsm = false
                latText = formatFakeCoordinate(lat)
                lngText = formatFakeCoordinate(lng)
                save(settings.copy(latitude = lat.toFloat(), longitude = lng.toFloat(), enabled = true))
                Toast.makeText(context, R.string.fake_location_selected, Toast.LENGTH_SHORT).show()
            },
        )
    }
}

@Composable
private fun GlasmioChatLayoutPage(title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var topMargin by remember { mutableStateOf(prefs.getFloat(Prefs.CHAT_TOP_BAR_SIDE_MARGIN_DP, 8f).coerceIn(0f, 24f)) }
    var bottomMargin by remember { mutableStateOf(prefs.getFloat(Prefs.CHAT_BOTTOM_BAR_SIDE_MARGIN_DP, 8f).coerceIn(0f, 24f)) }
    fun save() {
        prefs.edit()
            .putFloat(Prefs.CHAT_TOP_BAR_SIDE_MARGIN_DP, topMargin)
            .putFloat(Prefs.CHAT_BOTTOM_BAR_SIDE_MARGIN_DP, bottomMargin)
            .apply()
    }
    GlasmioPinnedListPage(title = title, onNavigateBack = onBack) {
        item {
            GlasmioCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    GlasmioSliderRow(
                        title = stringResource(R.string.chat_top_bar_side_margin),
                        valueText = "${topMargin.roundToInt()} dp",
                        value = topMargin,
                        range = 0f..24f,
                    ) { topMargin = it; save() }
                    GlasmioSliderRow(
                        title = stringResource(R.string.chat_bottom_bar_side_margin),
                        valueText = "${bottomMargin.roundToInt()} dp",
                        value = bottomMargin,
                        range = 0f..24f,
                    ) { bottomMargin = it; save() }
                }
            }
        }
    }
}

@Composable
internal fun GlasmioContactSelectorPage(
    title: String,
    prefsKey: String,
    onBack: () -> Unit,
) {
    UnifiedContactSelector(
        style = UiStyle.GLASMIO,
        title = title,
        source = ContactSelectorSource.CONTACTS,
        prefsKey = prefsKey,
        onBack = onBack,
    )
}

@Composable
internal fun GlasmioConversationFoldersPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var folders by remember { mutableStateOf(uiConversationFolders(context)) }
    var addToFolder by remember { mutableStateOf(prefs.getBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED, true)) }
    var openConfig by remember { mutableStateOf(prefs.getBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_OPEN_CONFIG, false)) }
    var editing by remember { mutableStateOf<ConversationFolder?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(ConversationFolderType.MANUAL) }
    var members by remember { mutableStateOf<Set<String>>(emptySet()) }
    var sqlSelect by remember { mutableStateOf("") }
    var sqlWhere by remember { mutableStateOf("") }
    var showPicker by remember { mutableStateOf(false) }
    fun reload() { folders = uiConversationFolders(context) }
    fun closeEditor() {
        editing = null
        showEditor = false
    }
    fun startEdit(folder: ConversationFolder?) {
        editing = folder
        name = folder?.name.orEmpty()
        type = folder?.type ?: ConversationFolderType.MANUAL
        members = folder?.members?.toSet() ?: emptySet()
        sqlSelect = folder?.selectFields.orEmpty()
        sqlWhere = folder?.whereClause.orEmpty()
        showEditor = true
    }
    if (showPicker) {
        UnifiedContactSelector(
            style = UiStyle.GLASMIO,
            title = stringResource(R.string.selector_title_folder_members),
            source = ContactSelectorSource.CONVERSATIONS,
            selected = members,
            onToggle = { username, checked ->
                members = if (checked) members + username else members - username
            },
            onBack = { showPicker = false },
            emptyText = stringResource(R.string.conversation_folders_load_empty),
        )
        return
    }
    GlasmioPinnedListPage(
        title = stringResource(R.string.feature_conversation_aggregation),
        onNavigateBack = onBack,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(
                    title = stringResource(R.string.feature_conversation_add_to_folder),
                    description = stringResource(R.string.conversation_add_to_folder_summary),
                    checked = addToFolder,
                    showTopSeparator = false,
                ) { addToFolder = it; prefs.edit().putBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_ENABLED, it).apply() }
                GlasmioSettingSwitch(
                    title = stringResource(R.string.conversation_add_to_folder_open_config),
                    description = stringResource(R.string.conversation_add_to_folder_open_config_summary),
                    checked = openConfig,
                    showTopSeparator = false,
                ) { openConfig = it; prefs.edit().putBoolean(Prefs.CONVERSATION_ADD_TO_FOLDER_OPEN_CONFIG, it).apply() }
            }
        }
        if (!showEditor) {
            item { GlasmioCardTitle(stringResource(R.string.conversation_folders_title)) }
            if (folders.isEmpty()) {
                item {
                    Text(stringResource(R.string.conversation_folders_empty), color = GlasmioTheme.colors.secondaryContent, modifier = Modifier.padding(horizontal = 16.dp))
                }
            } else {
                item {
                    GlasmioGroupedList {
                        folders.forEachIndexed { index, folder ->
                            GlasmioListRow(
                                title = folder.name,
                                subtitle = if (folder.type == ConversationFolderType.MANUAL) {
                                    context.getString(R.string.conversation_folders_type_count, uiConversationFolderTypeLabel(context, folder.type), folder.members.size)
                                } else {
                                    uiConversationFolderTypeLabel(context, folder.type)
                                },
                                showTopSeparator = index != 0,
                                onClick = { startEdit(folder) },
                            )
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlasmioButton(onClick = { startEdit(null) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.conversation_folders_new)) }
                    GlasmioButton(
                        onClick = {
                            reload()
                            uiReloadConversationFoldersIndex(context)
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.conversation_folders_reload)) }
                }
            }
        } else {
            item { GlasmioCardTitle(if (editing == null) stringResource(R.string.conversation_folders_create_title) else stringResource(R.string.conversation_folders_edit_title)) }
            item {
                GlasmioGroupedList {
                    GlasmioPreferenceEntry(
                        title = { Text(stringResource(R.string.conversation_folders_name)) },
                        showTopSeparator = false,
                        content = { GlasmioTextField(value = name, onValueChange = { name = it }) },
                    )
                    GlasmioPreferenceEntry(
                        title = { Text(stringResource(R.string.conversation_folders_type)) },
                        content = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ConversationFolderType.entries.forEach { option ->
                                    val selectedType = type == option
                                    GlasmioListRow(
                                        title = uiConversationFolderTypeLabel(context, option),
                                        showTopSeparator = false,
                                        trailing = { if (selectedType) SfIcon("checkmark", null, size = 16.dp, tint = GlasmioTheme.colors.accent) },
                                        onClick = { type = option },
                                    )
                                }
                            }
                        },
                    )
                    if (type == ConversationFolderType.MANUAL) {
                        GlasmioListRow(
                            title = stringResource(R.string.conversation_folders_members, members.size),
                            showTopSeparator = false,
                            onClick = { showPicker = true },
                        )
                    }
                    if (type == ConversationFolderType.SQL) {
                        GlasmioPreferenceEntry(
                            title = { Text(stringResource(R.string.conversation_folders_sql_select)) },
                            content = { GlasmioTextField(value = sqlSelect, onValueChange = { sqlSelect = it }) },
                        )
                        GlasmioPreferenceEntry(
                            title = { Text(stringResource(R.string.conversation_folders_sql_where)) },
                            description = stringResource(R.string.conversation_folders_sql_help),
                            content = { GlasmioTextField(value = sqlWhere, onValueChange = { sqlWhere = it }) },
                        )
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlasmioButton(
                        onClick = {
                            val folderName = name.trim()
                            if (folderName.isEmpty()) {
                                Toast.makeText(context, R.string.conversation_folders_name_required, Toast.LENGTH_SHORT).show()
                            } else {
                                val updated = ConversationFolder(
                                    id = editing?.id ?: com.stay.core.ConversationFolderStore.newId(),
                                    name = folderName,
                                    type = type,
                                    members = if (type == ConversationFolderType.MANUAL) members.toList().sorted() else emptyList(),
                                    selectFields = if (type == ConversationFolderType.SQL) sqlSelect else "",
                                    whereClause = if (type == ConversationFolderType.SQL) sqlWhere else "",
                                )
                                uiSaveConversationFolder(context, updated)
                                Toast.makeText(context, R.string.conversation_folders_saved, Toast.LENGTH_SHORT).show()
                                closeEditor()
                                reload()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.conversation_folders_save)) }
                    GlasmioButton(onClick = { closeEditor(); reload() }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.message_time_cancel))
                    }
                }
            }
            if (editing != null) {
                item {
                    GlasmioButton(
                        onClick = {
                            val id = editing?.id ?: return@GlasmioButton
                            uiDeleteConversationFolder(context, id)
                            closeEditor()
                            reload()
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    ) { Text(stringResource(R.string.conversation_folders_delete)) }
                }
            }
        }
    }
}

@Composable
internal fun GlasmioCustomAvatarPage(onBack: () -> Unit) {
    UnifiedContactSelector(
        style = UiStyle.GLASMIO,
        title = stringResource(R.string.selector_title_avatar),
        source = ContactSelectorSource.CONTACTS,
        avatarMode = true,
        onBack = onBack,
    )
}

@Composable
internal fun GlasmioAboutPage(
    status: ModuleStatus,
    uiStyle: UiStyle,
    onStyleSelected: (UiStyle) -> Unit,
    onOpenRoute: (GlasmioRoute) -> Unit,
) {
    val context = LocalContext.current
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    var easterTick by remember { mutableIntStateOf(0) }
    val versionName = UpdateCenter.currentVersionName(context)
    val sweep = remember { Animatable(-1f) }
    fun onWordmarkTap() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastTap > 1200L) taps = 0
        taps++
        lastTap = now
        if (taps >= 3) {
            taps = 0
            easterTick++
        }
    }
    LaunchedEffect(easterTick) {
        if (easterTick == 0) return@LaunchedEffect
        sweep.snapTo(-1f)
        sweep.animateTo(1f, tween(durationMillis = 720, easing = FastOutSlowInEasing))
    }
    GlasmioPinnedListPage(
        title = stringResource(R.string.tab_about),
        bottomPadding = 122.dp,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            GlasmioCard(Modifier.fillMaxWidth(), onClick = ::onWordmarkTap) {
                val accent = GlasmioTheme.colors.accent
                Box(Modifier.fillMaxWidth().height(116.dp)) {
                    Box(Modifier.matchParentSize().drawBehind {
                        val progress = sweep.value
                        if (progress > -1f && progress < 1f) {
                            val center = size.width * progress
                            val band = size.width * 0.45f
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        accent.copy(alpha = 0.16f),
                                        Color.Transparent,
                                    ),
                                    start = Offset(center - band, 0f),
                                    end = Offset(center + band, size.height),
                                ),
                                size = size,
                            )
                        }
                    })
                    Text(
                        text = "Stay",
                        fontSize = 76.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlasmioTheme.colors.accent.copy(alpha = 0.10f),
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp)
                            .graphicsLayer {
                                val progress = sweep.value
                                val pulse = if (progress > -1f && progress < 1f) {
                                    sin(((progress + 1f) / 2f) * PI.toFloat())
                                } else 0f
                                scaleX = 1f + 0.04f * pulse
                                scaleY = 1f + 0.04f * pulse
                            },
                    )
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text("Stay", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.about_wordmark_slogan), fontSize = 12.sp, color = GlasmioTheme.colors.secondaryContent)
                        Text(versionName, fontSize = 11.sp, color = GlasmioTheme.colors.secondaryContent)
                    }
                }
            }
        }
        item {
            GlasmioGroupedList {
                GlasmioListPreference(
                    title = { Text(stringResource(R.string.theme_title)) },
                    selectedValue = uiStyle,
                    values = UiStyle.entries,
                    valueText = { it.displayName },
                    onValueSelected = { if (it != uiStyle) onStyleSelected(it) },
                    showTopSeparator = false,
                )
                GlasmioListRow(
                    title = stringResource(R.string.log_title),
                    subtitle = stringResource(R.string.about_log_desc),
                    onClick = { LogExport.startCaptureAndOpenWeChat(context) },
                )
                GlasmioListRow(
                    title = stringResource(R.string.update_settings_title),
                    subtitle = stringResource(R.string.about_update_desc),
                    onClick = { onOpenRoute(GlasmioRoute.UpdateSettings) },
                )
                GlasmioListRow(
                    title = stringResource(R.string.about_stay_title),
                    subtitle = stringResource(R.string.about_stay_desc),
                    onClick = { onOpenRoute(GlasmioRoute.AboutStay) },
                )
            }
        }
        item { GlasmioCardTitle("致谢") }
        item {
            val credits = listOf(
                Triple("Stay", "GPL-3.0 · WeChat, Beyond the Ordinary", "https://github.com/diyiqiuye/Stay"),
                Triple("Glasmio", "Liquid Glass UI 框架", "https://github.com/NEORUAA/Glasmio"),
                Triple("Miuix", "Compose Miuix 组件库", "https://github.com/compose-miuix-ui/miuix"),
            )
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                flingBehavior = rememberGlasmioFlingBehavior(),
            ) {
                items(credits, key = { it.first }) { (name, desc, url) ->
                    GlasmioCard(
                        modifier = Modifier.width(210.dp),
                        onClick = { UrlOpener.open(context, url) },
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SfIcon("sparkles", contentDescription = null, size = 16.dp, tint = GlasmioTheme.colors.accent)
                            Text(name, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(desc, fontSize = 11.sp, color = GlasmioTheme.colors.secondaryContent, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GlasmioUpdateSettingsPage(
    onBack: () -> Unit,
    onOpenRoute: (GlasmioRoute) -> Unit,
) {
    val context = LocalContext.current
    val versionName = UpdateCenter.currentVersionName(context)
    var hidden by remember { mutableStateOf(LauncherIcon.isHidden(context)) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    GlasmioPinnedListPage(title = stringResource(R.string.update_settings_title), onNavigateBack = onBack) {
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(
                    title = stringResource(R.string.hide_icon_title),
                    description = when {
                        busy -> stringResource(R.string.hide_icon_busy_summary)
                        failed -> stringResource(R.string.hide_icon_failed_summary)
                        hidden -> stringResource(R.string.hide_icon_hidden_summary)
                        else -> stringResource(R.string.hide_icon_summary)
                    },
                    checked = hidden,
                    showTopSeparator = false,
                ) { target ->
                    if (!busy) {
                        busy = true
                        failed = false
                        LauncherIcon.setHiddenAsync(context, target) { ok ->
                            busy = false
                            if (ok) hidden = target else failed = true
                        }
                    }
                }
                GlasmioListRow(
                    title = stringResource(R.string.about_stay_title),
                    detail = stringResource(R.string.about_stay_version_format, versionName),
                    onClick = { onOpenRoute(GlasmioRoute.AboutStay) },
                )
            }
        }
    }
}

@Composable
internal fun GlasmioAboutStayPage(
    onBack: () -> Unit,
    onOpenRoute: (GlasmioRoute) -> Unit,
) {
    val context = LocalContext.current
    val versionName = UpdateCenter.currentVersionName(context)
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf("") }
    var updateUrl by remember { mutableStateOf<String?>(null) }
    fun checkUpdate() {
        if (!UpdateCenter.checking) {
            updateMessage = context.getString(R.string.update_checking)
            updateUrl = null
            showUpdateDialog = true
            UpdateCenter.checkManual(context) { result ->
                updateMessage = when (result) {
                    UpdateCheckResult.UPDATE_FOUND -> context.getString(R.string.update_found_message, UpdateCenter.latestRelease?.tag.orEmpty())
                    UpdateCheckResult.UP_TO_DATE -> context.getString(R.string.update_latest)
                    UpdateCheckResult.FAILED -> context.getString(R.string.update_failed)
                }
                updateUrl = if (result == UpdateCheckResult.UPDATE_FOUND) {
                    val release = UpdateCenter.latestRelease
                    release?.htmlUrl?.takeIf { it.isNotBlank() }
                        ?: "https://github.com/diyiqiuye/Stay/releases/tag/${release?.tag.orEmpty()}"
                } else null
            }
        }
    }
    GlasmioPinnedListPage(title = stringResource(R.string.about_stay_title), onNavigateBack = onBack, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(88.dp).clip(RoundedCornerShape(22.dp)).background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.stay_foreground),
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier.size(66.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.app_name), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.about_stay_version_format, versionName), fontSize = 13.sp, color = GlasmioTheme.colors.secondaryContent)
            }
        }
        item {
            GlasmioGroupedList {
                GlasmioListRow(title = stringResource(R.string.update_history_title), showTopSeparator = false, onClick = { onOpenRoute(GlasmioRoute.UpdateHistory) })
                GlasmioListRow(title = stringResource(R.string.about_stay_version_update), onClick = { checkUpdate() })
                GlasmioListRow(title = stringResource(R.string.about_stay_join_group), onClick = { UrlOpener.open(context, "https://t.me/QiuYestay") })
                GlasmioListRow(title = stringResource(R.string.about_stay_project_title), detail = stringResource(R.string.about_stay_project_summary), onClick = { UrlOpener.open(context, "https://github.com/diyiqiuye/Stay") })
            }
        }
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.about_stay_tagline), fontSize = 12.sp, color = GlasmioTheme.colors.secondaryContent, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.about_stay_license), fontSize = 12.sp, color = GlasmioTheme.colors.secondaryContent, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.about_stay_disclaimer), fontSize = 12.sp, color = GlasmioTheme.colors.secondaryContent, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.about_stay_affiliation), fontSize = 12.sp, color = GlasmioTheme.colors.secondaryContent, textAlign = TextAlign.Center)
            }
        }
    }
    if (showUpdateDialog) {
        GlasmioAlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            title = stringResource(R.string.update_dialog_title),
            message = updateMessage,
            buttons = buildList {
                add(GlasmioAlertButtonSpec(stringResource(R.string.update_dialog_close), { showUpdateDialog = false }, role = GlasmioAlertButtonRole.Cancel))
                updateUrl?.let { url ->
                    add(GlasmioAlertButtonSpec(stringResource(R.string.update_dialog_update), {
                        showUpdateDialog = false
                        UrlOpener.open(context, url)
                    }))
                }
            },
        )
    }
}

@Composable
internal fun GlasmioUpdateHistoryPage(onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { UpdateCenter.refreshHistory(context) }
    GlasmioPinnedListPage(title = stringResource(R.string.update_history_title), onNavigateBack = onBack, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (UpdateCenter.history.isEmpty() && UpdateCenter.historyLoading) {
            item { Text(stringResource(R.string.update_checking), color = GlasmioTheme.colors.secondaryContent, modifier = Modifier.padding(16.dp)) }
        } else if (UpdateCenter.history.isEmpty() && UpdateCenter.historyError) {
            item { Text(stringResource(R.string.update_failed), color = GlasmioTheme.colors.secondaryContent, modifier = Modifier.padding(16.dp)) }
        } else if (UpdateCenter.history.isEmpty()) {
            item { Text("暂无更新记录", color = GlasmioTheme.colors.secondaryContent, modifier = Modifier.padding(16.dp)) }
        } else {
            item {
                GlasmioGroupedList {
                    UpdateCenter.history.forEachIndexed { index, release ->
                        GlasmioListRow(
                            title = release.tag.ifBlank { release.title },
                            subtitle = UpdateCenter.formatDate(release.publishedAt),
                            showTopSeparator = index != 0,
                            onClick = { release.htmlUrl.takeIf { it.isNotBlank() }?.let { UrlOpener.open(context, it) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun GlasmioWallpaperPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var enabled by remember { mutableStateOf(prefs.getBoolean(Prefs.WALLPAPER_ENABLED, false)) }
    var alpha by remember { mutableStateOf(prefs.getFloat(Prefs.WALLPAPER_ALPHA, 0.15f).coerceIn(0.10f, 0.50f)) }
    var revision by remember { mutableIntStateOf(0) }
    val file = remember(revision) { uiWallpaperFile(context) }
    val preview = remember(revision) {
        if (file.isFile) runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull() else null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val ok = uiSaveWallpaper(context, uri)
            Toast.makeText(
                context,
                if (ok) R.string.wallpaper_saved else R.string.wallpaper_save_failed,
                Toast.LENGTH_SHORT,
            ).show()
            if (ok) {
                enabled = true
                revision++
            }
        }
    }
    fun launchPicker() {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    GlasmioPinnedListPage(
        title = stringResource(R.string.wallpaper_title),
        onNavigateBack = onBack,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            GlasmioGroupedList {
                GlasmioSettingSwitch(
                    title = stringResource(R.string.wallpaper_enable_title),
                    description = stringResource(R.string.wallpaper_enable_summary),
                    checked = enabled,
                    showTopSeparator = false,
                ) { checked ->
                    if (checked && !file.isFile) {
                        launchPicker()
                    } else {
                        enabled = checked
                        uiSetWallpaperEnabled(context, checked)
                        revision++
                    }
                }
            }
        }
        item {
            GlasmioCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                if (preview != null) {
                    Image(
                        bitmap = preview,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                            .clip(RoundedCornerShape(18.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.wallpaper_empty),
                            color = GlasmioTheme.colors.secondaryContent,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
        item {
            GlasmioCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    GlasmioSliderRow(
                        title = stringResource(R.string.wallpaper_alpha_title),
                        valueText = "${(alpha * 100).roundToInt()}%",
                        value = alpha,
                        range = 0.10f..0.50f,
                    ) {
                        alpha = it.coerceIn(0.10f, 0.50f)
                        uiSetWallpaperAlpha(context, alpha)
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlasmioButton(onClick = { launchPicker() }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.wallpaper_pick))
                }
                GlasmioButton(
                    onClick = {
                        uiClearWallpaper(context)
                        enabled = false
                        revision++
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.wallpaper_clear))
                }
            }
        }
    }
}
