package com.stay.liquidglass.targets

import com.stay.liquidglass.hook.adapters.wechat.targetSpec as weChatSpec

/** Stay only targets WeChat, so the registry contains the single adapted app. */
internal object TargetSpecRegistry {
    val all: List<TargetSpec> = listOf(weChatSpec)
    val byKey: Map<String, TargetSpec> = all.associateBy(TargetSpec::key)
}
