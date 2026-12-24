package com.stay.liquidglass.rendering

internal interface FirstVisitPresentation {
    fun begin(index: Int)
    fun nativeDispatched(index: Int)
    fun cancel()
}
