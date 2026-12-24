package com.stay.liquidglass.targets

enum class AdapterSource {
    DEDICATED,
    GENERIC_FALLBACK,
}

data class HideOption(val label: String, val index: Int)

data class HookSignal(val className: String, val methods: List<String>)

data class TargetSpec(
    val key: String,
    val packageName: String,
    val displayName: String,
    val source: AdapterSource,
    val activityHints: Set<String> = emptySet(),
    val idHints: Set<String> = emptySet(),
    val classHints: Set<String> = emptySet(),
    val textHints: Set<String> = emptySet(),
    val preferredSlots: IntRange = 2..6,
    val hideOptions: List<HideOption> = emptyList(),
    val supportsPostButton: Boolean = false,
    val supportsChannel: Boolean = false,
    val defaultIconOnly: Boolean = false,
    val defaultHiddenMask: Int = 0,
    val defaultAccentColor: Int = -30208,
    val entryLabels: List<String> = emptyList(),
    val automaticEntryIndices: Set<Int> = emptySet(),
    val hookSignals: List<HookSignal> = emptyList(),
    val drawsNavigationInOptics: Boolean = false,
    val glassAccentColor: Int? = null,
    val sceneVisibilityAnimation: Boolean = false,
    val aliasPackages: Set<String> = emptySet(),
    val uiProcessSuffixes: Set<String> = emptySet(),
    val processHookInstaller: ((android.content.Context, ClassLoader) -> Unit)? = null,
    val processHooksAlwaysEnabled: Boolean = false,
    val installUiHooks: Boolean = true,
    val ownsFloatingWindowHooks: Boolean = false,
    val hooksAllProcesses: Boolean = false,
    val alwaysShowInManager: Boolean = false,
    val defaultDetachedPublish: Boolean = false,
) {
    fun covers(packageName: String): Boolean =
        packageName == this.packageName || packageName in aliasPackages
}

object AppCatalog {
    private val archivedKeys = setOf(
        "mi_phone", "mi_calendar", "mi_notes",
        "mi_messages", "hellobike",
        "mi_file_manager", "mi_theme", "system_picker",
        "qishui",
    )
    private val allTargets: List<TargetSpec> = TargetSpecRegistry.all
    val targets: List<TargetSpec> = allTargets.filterNot { it.key in archivedKeys }
    val uiTargets: List<TargetSpec> = targets.filter { it.installUiHooks }
    private val byPackage = targets.associateBy(TargetSpec::packageName)
    private val byAlias = targets.flatMap { spec ->
        spec.aliasPackages.map { pkg -> pkg to spec }
    }.toMap()
    fun forPackage(packageName: String): TargetSpec? =
        byPackage[packageName] ?: byAlias[packageName]
}
