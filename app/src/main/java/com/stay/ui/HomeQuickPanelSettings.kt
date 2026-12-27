package com.stay.ui

import android.content.SharedPreferences
import com.stay.core.Prefs

internal data class HomeQuickPanelSettings(
    val enabled: Boolean = false,
    val cardTime: Boolean = true,
    val cardWallet: Boolean = true,
    val cardHitokoto: Boolean = true,
    val actMarkRead: Boolean = true,
    val actScan: Boolean = true,
    val actPay: Boolean = true,
    val actAddFriend: Boolean = true,
    val actMoments: Boolean = true,
    val longPressFold: Boolean = true,
)

internal fun loadHomeQuickPanelSettings(prefs: SharedPreferences): HomeQuickPanelSettings =
    HomeQuickPanelSettings(
        enabled = prefs.getBoolean(Prefs.HOME_QUICK_PANEL_ENABLED, false),
        cardTime = prefs.getBoolean(Prefs.HOME_QUICK_PANEL_CARD_TIME, true),
        cardWallet = prefs.getBoolean(Prefs.HOME_QUICK_PANEL_CARD_WALLET, true),
        cardHitokoto = prefs.getBoolean(Prefs.HOME_QUICK_PANEL_CARD_HITOKOTO, true),
        actMarkRead = prefs.getBoolean(Prefs.HOME_QUICK_PANEL_ACT_MARK_READ, true),
        actScan = prefs.getBoolean(Prefs.HOME_QUICK_PANEL_ACT_SCAN, true),
        actPay = prefs.getBoolean(Prefs.HOME_QUICK_PANEL_ACT_PAY, true),
        actAddFriend = prefs.getBoolean(Prefs.HOME_QUICK_PANEL_ACT_ADD_FRIEND, true),
        actMoments = prefs.getBoolean(Prefs.HOME_QUICK_PANEL_ACT_MOMENTS, true),
        longPressFold = prefs.getBoolean(Prefs.HOME_QUICK_PANEL_LONG_PRESS_FOLD, true),
    )

internal fun saveHomeQuickPanelSettings(prefs: SharedPreferences, value: HomeQuickPanelSettings) {
    prefs.edit()
        .putBoolean(Prefs.HOME_QUICK_PANEL_ENABLED, value.enabled)
        .putBoolean(Prefs.HOME_QUICK_PANEL_CARD_TIME, value.cardTime)
        .putBoolean(Prefs.HOME_QUICK_PANEL_CARD_WALLET, value.cardWallet)
        .putBoolean(Prefs.HOME_QUICK_PANEL_CARD_HITOKOTO, value.cardHitokoto)
        .putBoolean(Prefs.HOME_QUICK_PANEL_ACT_MARK_READ, value.actMarkRead)
        .putBoolean(Prefs.HOME_QUICK_PANEL_ACT_SCAN, value.actScan)
        .putBoolean(Prefs.HOME_QUICK_PANEL_ACT_PAY, value.actPay)
        .putBoolean(Prefs.HOME_QUICK_PANEL_ACT_ADD_FRIEND, value.actAddFriend)
        .putBoolean(Prefs.HOME_QUICK_PANEL_ACT_MOMENTS, value.actMoments)
        .putBoolean(Prefs.HOME_QUICK_PANEL_LONG_PRESS_FOLD, value.longPressFold)
        .apply()
}
