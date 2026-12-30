package com.stay.core

enum class HomeQuickPanelLongPressAction(val storageValue: String) {
    OPEN_FOLDED("open_folded"),
    TOGGLE_PINNED("toggle_pinned"),
    NONE("none");

    companion object {
        fun fromStored(value: String?): HomeQuickPanelLongPressAction? =
            entries.firstOrNull { it.storageValue == value }
    }
}
