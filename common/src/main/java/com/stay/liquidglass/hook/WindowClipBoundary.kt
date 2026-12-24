package com.stay.liquidglass.hook

import android.view.View

internal fun View.isWindowClipBoundary(): Boolean =
    id == android.R.id.content || parent !is View || this === rootView
