package com.stay.ui

import java.text.Collator
import java.util.Locale

private val contactNameCollator: Collator = Collator.getInstance(Locale.CHINESE)

/** Selected contacts first, each group ordered by localized name then username. */
internal fun sortedContactList(
    contacts: List<AvatarContact>,
    selected: Set<String>,
): List<AvatarContact> = contacts.sortedWith(
    compareBy<AvatarContact> { it.username !in selected }
        .thenBy(contactNameCollator) { it.display }
        .thenBy { it.username },
)
