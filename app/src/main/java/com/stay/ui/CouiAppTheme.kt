package com.stay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogMaterial
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiDarkTheme

@Composable
internal fun CouiAppTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val colors = remember(dark) {
        val dynamic = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        dynamic.copy(surface = dynamic.surfaceContainer, background = dynamic.surfaceContainer)
    }
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(
            LocalCouiDarkTheme provides dark,
            LocalContentColor provides colors.onBackground,
        ) {

            ProvideCouiMenuBackdrop(isolateContent = false) { windowSource ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(windowSource)
                        .background(colors.background),
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
internal fun rememberCouiDialogMaterial(): CouiDialogMaterial? {
    val windowBackdrop = rememberCouiWindowBackdrop()
    return if (windowBackdrop != null && CouiDialogDefaults.isMaterialSupported()) {
        CouiDialogDefaults.material(CouiTheme.isDark)
    } else {
        null
    }
}
