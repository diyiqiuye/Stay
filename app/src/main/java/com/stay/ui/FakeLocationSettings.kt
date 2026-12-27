package com.stay.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.stay.R
import com.stay.core.Core
import com.stay.core.Prefs
import java.util.Locale

internal data class FakeLocationSettings(
    val enabled: Boolean = false,
    val latitude: Float = Prefs.DEFAULT_FAKE_LOCATION_LAT,
    val longitude: Float = Prefs.DEFAULT_FAKE_LOCATION_LNG,
    val randomEnabled: Boolean = false,
    val randomRadiusM: Int = 100,
    val randomIntervalSec: Int = 30,
)

internal fun loadFakeLocationSettings(prefs: SharedPreferences): FakeLocationSettings =
    FakeLocationSettings(
        enabled = prefs.getBoolean(Prefs.FAKE_LOCATION_ENABLED, false) ||
            prefs.getBoolean(Prefs.FAKE_LOCATION_RANDOM_ENABLED, false),
        latitude = prefs.getFloat(Prefs.FAKE_LOCATION_LAT, Prefs.DEFAULT_FAKE_LOCATION_LAT),
        longitude = prefs.getFloat(Prefs.FAKE_LOCATION_LNG, Prefs.DEFAULT_FAKE_LOCATION_LNG),
        randomEnabled = prefs.getBoolean(Prefs.FAKE_LOCATION_RANDOM_ENABLED, false),
        randomRadiusM = prefs.getInt(Prefs.FAKE_LOCATION_RANDOM_RADIUS_M, 100).coerceIn(10, 2000),
        randomIntervalSec = prefs.getInt(Prefs.FAKE_LOCATION_RANDOM_INTERVAL_SEC, 30).coerceIn(1, 3600),
    )

internal fun saveFakeLocationSettings(prefs: SharedPreferences, settings: FakeLocationSettings) {
    prefs.edit()
        .putBoolean(Prefs.FAKE_LOCATION_ENABLED, settings.enabled)
        .putFloat(Prefs.FAKE_LOCATION_LAT, settings.latitude.coerceIn(-90f, 90f))
        .putFloat(Prefs.FAKE_LOCATION_LNG, settings.longitude.coerceIn(-180f, 180f))
        .putBoolean(Prefs.FAKE_LOCATION_RANDOM_ENABLED, settings.randomEnabled)
        .putInt(Prefs.FAKE_LOCATION_RANDOM_RADIUS_M, settings.randomRadiusM.coerceIn(10, 2000))
        .putInt(Prefs.FAKE_LOCATION_RANDOM_INTERVAL_SEC, settings.randomIntervalSec.coerceIn(1, 3600))
        .apply()
}

internal fun saveFakeLocationEnabled(prefs: SharedPreferences, enabled: Boolean) {
    prefs.edit().putBoolean(Prefs.FAKE_LOCATION_ENABLED, enabled).apply()
}

internal fun saveFakeLocationRandom(prefs: SharedPreferences, enabled: Boolean, radiusM: Int, intervalSec: Int) {
    val editor = prefs.edit()
        .putBoolean(Prefs.FAKE_LOCATION_RANDOM_ENABLED, enabled)
        .putInt(Prefs.FAKE_LOCATION_RANDOM_RADIUS_M, radiusM.coerceIn(10, 2000))
        .putInt(Prefs.FAKE_LOCATION_RANDOM_INTERVAL_SEC, intervalSec.coerceIn(1, 3600))
    if (enabled) editor.putBoolean(Prefs.FAKE_LOCATION_ENABLED, true)
    editor.apply()
}

internal fun saveFakeLocationCoordinates(prefs: SharedPreferences, latitude: Float, longitude: Float) {
    prefs.edit()
        .putFloat(Prefs.FAKE_LOCATION_LAT, latitude.coerceIn(-90f, 90f))
        .putFloat(Prefs.FAKE_LOCATION_LNG, longitude.coerceIn(-180f, 180f))
        .apply()
}

internal fun formatFakeCoordinate(value: Float): String =
    String.format(Locale.US, "%.6f", value)

internal fun formatFakeCoordinate(value: Double): String =
    String.format(Locale.US, "%.6f", value)

internal fun parseFakeCoordinatePair(latText: String, lngText: String): Pair<Float, Float>? {
    val lat = latText.trim().toFloatOrNull() ?: return null
    val lng = lngText.trim().toFloatOrNull() ?: return null
    if (lat !in -90f..90f || lng !in -180f..180f) return null
    return lat to lng
}

internal fun uiLaunchWechatLocationPicker(context: Context) {
    val appContext = context.applicationContext
    Toast.makeText(appContext, R.string.fake_location_launching, Toast.LENGTH_SHORT).show()
    Thread {
        val result = runCatching {
            val process = ProcessBuilder(
                "su",
                "-c",
                "am start -n ${Core.HOST_PACKAGE}/com.tencent.mm.plugin.location.ui.RedirectUI --ei map_view_type 8",
            ).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor() to output
        }.getOrNull()
        val output = result?.second.orEmpty()
        val ok = result != null && result.first == 0 &&
            output.contains("Starting", ignoreCase = true) &&
            !output.contains("Error", ignoreCase = true) &&
            !output.contains("Exception", ignoreCase = true)
        if (!ok) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(appContext, R.string.fake_location_launch_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }.apply {
        name = "StayFakeLocationLaunch"
        isDaemon = true
        start()
    }
}

internal fun uiRegisterFakeLocationResultReceiver(context: Context, receiver: BroadcastReceiver) {
    val filter = IntentFilter(Core.ACTION_FAKE_LOCATION_RESULT)
    if (Build.VERSION.SDK_INT >= 33) {
        context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
    } else {
        @Suppress("DEPRECATION")
        context.registerReceiver(receiver, filter)
    }
}

internal fun uiReadFakeLocationResult(intent: Intent?): Pair<Float, Float>? {
    if (intent?.action != Core.ACTION_FAKE_LOCATION_RESULT) return null
    if (intent.getBooleanExtra(Core.EXTRA_FAKE_LOCATION_CANCELLED, false)) return null
    val lat = intent.getFloatExtra(Core.EXTRA_FAKE_LOCATION_LAT, Float.NaN)
    val lng = intent.getFloatExtra(Core.EXTRA_FAKE_LOCATION_LNG, Float.NaN)
    if (lat.isNaN() || lng.isNaN()) return null
    if (lat !in -90f..90f || lng !in -180f..180f) return null
    return lat to lng
}
