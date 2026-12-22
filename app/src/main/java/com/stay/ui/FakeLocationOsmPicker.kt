package com.stay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.stay.R
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Location
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.util.Locale

private const val MAP_BACKGROUND = 0xFFEDEAE4.toInt()

private val AMAP_TILE_SOURCE = object : OnlineTileSourceBase(
    "AMap",
    3,
    18,
    256,
    "",
    arrayOf("https://webrd01.is.autonavi.com/appmaptile"),
    "© 高德地图",
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val sub = (x + y) % 4 + 1
        return "https://webrd0$sub.is.autonavi.com/appmaptile" +
            "?lang=zh_cn&size=1&scale=1&style=8&x=$x&y=$y&z=$z"
    }
}

private data class PickerPalette(
    val background: Color,
    val surface: Color,
    val title: Color,
    val summary: Color,
    val accent: Color,
)

@Composable
internal fun FakeLocationOsmPickerDialog(
    initialLatitude: Double,
    initialLongitude: Double,
    onDismiss: () -> Unit,
    onLocationSelected: (Double, Double) -> Unit,
) {
    val context = LocalContext.current
    val style = remember(context) { UiStyleStore.read(context) }
    val dark = isSystemInDarkTheme()
    val palette = if (style == UiStyle.COUI) {
        val colors = CouiPageDefaults.themeColors(dark)
        PickerPalette(
            background = colors.background,
            surface = colors.card,
            title = colors.title,
            summary = colors.summary,
            accent = colors.accent,
        )
    } else {
        val colors = MiuixTheme.colorScheme
        PickerPalette(
            background = colors.background,
            surface = colors.surface,
            title = colors.onSurface,
            summary = colors.onSurface.copy(alpha = 0.6f),
            accent = colors.primary,
        )
    }
    val pinIcon = if (style == UiStyle.MIUIX) MiuixIcons.Location else CouiIcons.Filled.Location
    val materialColors = remember(dark) {
        if (dark) darkColorScheme() else lightColorScheme()
    }

    var pickedPoint by remember {
        mutableStateOf(GeoPoint(initialLatitude, initialLongitude))
    }
    var showManualDialog by remember { mutableStateOf(false) }
    val mapViewRef = remember { mutableStateOf<MapView?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        MaterialTheme(colorScheme = materialColors) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.background),
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        runCatching {
                            val config = Configuration.getInstance()
                            config.userAgentValue = ctx.packageName
                            val base = File(ctx.cacheDir, "osmdroid")
                            config.osmdroidBasePath = base
                            config.osmdroidTileCache = File(base, "tiles")
                        }
                        val mapView = MapView(ctx)
                        mapView.setTileSource(AMAP_TILE_SOURCE)
                        mapView.setMultiTouchControls(true)
                        mapView.minZoomLevel = 3.0
                        mapView.maxZoomLevel = 18.0
                        mapView.controller.setZoom(16.0)
                        mapView.controller.setCenter(pickedPoint)
                        mapView.setBackgroundColor(MAP_BACKGROUND)
                        mapView.addMapListener(object : MapListener {
                            private fun syncCenter() {
                                mapView.post {
                                    val center = mapView.mapCenter ?: return@post
                                    pickedPoint = GeoPoint(center.latitude, center.longitude)
                                }
                            }

                            override fun onScroll(event: ScrollEvent?): Boolean {
                                syncCenter()
                                return false
                            }

                            override fun onZoom(event: ZoomEvent?): Boolean {
                                syncCenter()
                                return false
                            }
                        })
                        mapViewRef.value = mapView
                        mapView
                    },
                    onRelease = { mapView ->
                        if (mapViewRef.value === mapView) mapViewRef.value = null
                        runCatching { mapView.onDetach() }
                    },
                )

                Icon(
                    imageVector = pinIcon,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(46.dp)
                        .offset(y = (-23).dp),
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ZoomButton(
                        label = "+",
                        palette = palette,
                        onClick = { mapViewRef.value?.controller?.zoomIn() },
                    )
                    ZoomButton(
                        label = "−",
                        palette = palette,
                        onClick = { mapViewRef.value?.controller?.zoomOut() },
                    )
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = palette.surface,
                    shadowElevation = 6.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.widthIn(min = 64.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.fake_location_cancel),
                                color = palette.summary,
                                fontSize = 15.sp,
                            )
                        }
                        Text(
                            text = stringResource(R.string.fake_location_pick_title),
                            modifier = Modifier.weight(1f),
                            color = palette.title,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        TextButton(
                            onClick = {
                                onLocationSelected(pickedPoint.latitude, pickedPoint.longitude)
                            },
                            modifier = Modifier.widthIn(min = 64.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.fake_location_confirm),
                                color = palette.accent,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .clickable { showManualDialog = true },
                    shape = RoundedCornerShape(24.dp),
                    color = palette.surface,
                    shadowElevation = 6.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.fake_location_latitude),
                                    color = palette.summary,
                                    fontSize = 12.sp,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = formatFakeCoordinate(pickedPoint.latitude),
                                    color = palette.title,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(36.dp)
                                    .background(palette.summary.copy(alpha = 0.25f)),
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 18.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.fake_location_longitude),
                                    color = palette.summary,
                                    fontSize = 12.sp,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = formatFakeCoordinate(pickedPoint.longitude),
                                    color = palette.title,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.fake_location_manual_hint),
                            color = palette.summary.copy(alpha = 0.75f),
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            if (showManualDialog) {
                ManualCoordinateDialog(
                    initialLatitude = pickedPoint.latitude,
                    initialLongitude = pickedPoint.longitude,
                    onDismiss = { showManualDialog = false },
                    onConfirm = { lat, lng ->
                        showManualDialog = false
                        val newPoint = GeoPoint(lat, lng)
                        pickedPoint = newPoint
                        mapViewRef.value?.let { mapView ->
                            mapView.controller.animateTo(newPoint)
                            mapView.invalidate()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ZoomButton(
    label: String,
    palette: PickerPalette,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .size(42.dp)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = palette.surface,
        shadowElevation = 4.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = palette.title,
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun ManualCoordinateDialog(
    initialLatitude: Double,
    initialLongitude: Double,
    onDismiss: () -> Unit,
    onConfirm: (Double, Double) -> Unit,
) {
    var latText by remember {
        mutableStateOf(String.format(Locale.US, "%.6f", initialLatitude))
    }
    var lngText by remember {
        mutableStateOf(String.format(Locale.US, "%.6f", initialLongitude))
    }
    var error by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fake_location_manual_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = latText,
                    onValueChange = {
                        latText = it
                        error = false
                    },
                    label = { Text(stringResource(R.string.fake_location_latitude)) },
                    isError = error,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = lngText,
                    onValueChange = {
                        lngText = it
                        error = false
                    },
                    label = { Text(stringResource(R.string.fake_location_longitude)) },
                    isError = error,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error) {
                    Text(
                        text = stringResource(R.string.fake_location_invalid),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val lat = latText.trim().toDoubleOrNull()
                    val lng = lngText.trim().toDoubleOrNull()
                    if (lat == null || lng == null || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
                        error = true
                    } else {
                        onConfirm(lat, lng)
                    }
                },
            ) {
                Text(stringResource(R.string.fake_location_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.fake_location_cancel))
            }
        },
    )
}
