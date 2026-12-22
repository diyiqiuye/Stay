package com.stay.hook

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ImageView
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Port of WeKit's FakeLocation adapted to WeChat 8.0.81 (3240).
 *
 * Location callbacks are matched by DexKit symbols from [com.stay.dex.Resolver].
 * On the first callback we hook getLatitude/getLongitude on the runtime
 * TencentLocation implementation and return the configured coordinates.
 */
object FakeLocationHook {

    private const val TAG = "FakeLocation"
    private const val LOCATION_REQUEST_CODE = 6
    private const val LOCATION_ICON_NAME = "panel_icon_location"
    private const val LOCATION_ITEM_NAME = "location"

    private val locationIntentRegex =
        Regex("""lat ([-+]?[0-9]*\.?[0-9]+);lng ([-+]?[0-9]*\.?[0-9]+);""")

    private val hookedLocationClasses = ConcurrentHashMap.newKeySet<Class<*>>()
    private val hookedLocationMethods = ConcurrentHashMap.newKeySet<Method>()
    private val hookedLongClickClasses = ConcurrentHashMap.newKeySet<Class<*>>()
    private val locationItemViews = Collections.newSetFromMap(WeakHashMap<View, Boolean>())

    @Volatile
    private var installed = false

    fun install(loader: ClassLoader) {
        if (!installed) {
            synchronized(this) {
                if (!installed) {
                    installed = true
                    installHooks(loader)
                }
            }
        }
    }

    private fun installHooks(loader: ClassLoader) {
        hookLocationCallback(Symbols.fakeLocationListener, 0, "SLocationListener")
        hookLocationCallback(Symbols.fakeLocationListenerWgs84, 0, "SLocationListenerWgs84")
        hookLocationCallback(Symbols.fakeLocationDefaultManager, 1, "DefaultTencentLocationManager")
        hookAppGridGetView(Symbols.fakeLocationAppGridGetView)
        hookRedirectUi(loader)
        Log2.i(
            "[$TAG] installed listener=${Symbols.fakeLocationListener?.name}, " +
                "wgs84=${Symbols.fakeLocationListenerWgs84?.name}, " +
                "defaultManager=${Symbols.fakeLocationDefaultManager?.name}, " +
                "appGrid=${Symbols.fakeLocationAppGridGetView?.name}",
        )
    }

    private fun hookLocationCallback(method: Method?, locationArgIndex: Int, label: String) {
        if (method == null) {
            Log2.w("[$TAG] $label method not resolved")
            return
        }
        runCatching {
            method.isAccessible = true
            Hooks.hookMethod(
                method,
                object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.fakeLocationEnabled()) return
                        val location = param.args.getOrNull(locationArgIndex) ?: return
                        hookTencentLocation(location)
                    }
                },
            )
        }.onFailure {
            Log2.w("[$TAG] hook $label failed: ${method.name} ${it.message}")
        }
    }

    private fun hookTencentLocation(location: Any) {
        val locationClass = location.javaClass
        if (locationClass in hookedLocationClasses) return

        val latitudeMethod = findNoArgMethod(locationClass, "getLatitude")
        val longitudeMethod = findNoArgMethod(locationClass, "getLongitude")
        if (latitudeMethod == null || longitudeMethod == null) {
            Log2.w("[$TAG] TencentLocation getters not found on ${locationClass.name}")
            return
        }

        synchronized(this) {
            if (!hookedLocationClasses.add(locationClass)) return
        }

        hookCoordinateGetter(latitudeMethod, true)
        hookCoordinateGetter(longitudeMethod, false)
        Log2.i("[$TAG] hooked ${locationClass.name} getLatitude/getLongitude")
    }

    private fun hookCoordinateGetter(method: Method, latitude: Boolean) {
        if (!hookedLocationMethods.add(method)) return
        runCatching {
            method.isAccessible = true
            Hooks.hookMethod(
                method,
                object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.fakeLocationEnabled()) return
                        param.result = if (latitude) {
                            Prefs.fakeLocationLat().toDouble()
                        } else {
                            Prefs.fakeLocationLng().toDouble()
                        }
                    }
                },
            )
        }.onFailure {
            hookedLocationMethods.remove(method)
            Log2.w("[$TAG] hook ${method.name} failed: ${it.message}")
        }
    }

    private fun findNoArgMethod(clazz: Class<*>, name: String): Method? {
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            current.declaredMethods.firstOrNull { it.name == name && it.parameterTypes.isEmpty() }
                ?.let { return it }
            current = current.superclass
        }
        return runCatching { clazz.getMethod(name) }.getOrNull()
    }

    private fun hookAppGridGetView(method: Method?) {
        if (method == null) {
            Log2.w("[$TAG] AppGrid.getView not resolved")
            return
        }
        runCatching {
            method.isAccessible = true
            Hooks.hookMethod(
                method,
                object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        val itemView = param.result as? View ?: return
                        val isLocation = isLocationItem(itemView)
                        synchronized(locationItemViews) {
                            if (isLocation) {
                                locationItemViews.add(itemView)
                            } else {
                                locationItemViews.remove(itemView)
                            }
                        }
                        if (!isLocation) return
                        val appGrid = param.args.getOrNull(2) as? AdapterView<*> ?: return
                        val listener = appGrid.onItemLongClickListener ?: return
                        hookLongClickListener(listener)
                    }
                },
            )
        }.onFailure {
            Log2.w("[$TAG] hook AppGrid.getView failed: ${it.message}")
        }
    }

    private fun hookLongClickListener(listener: AdapterView.OnItemLongClickListener) {
        val listenerClass = listener.javaClass
        if (listenerClass in hookedLongClickClasses) return

        val method = findLongClickMethod(listenerClass)
        if (method == null) {
            Log2.w("[$TAG] onItemLongClick not found on ${listenerClass.name}")
            return
        }
        synchronized(this) {
            if (!hookedLongClickClasses.add(listenerClass)) return
        }

        runCatching {
            method.isAccessible = true
            Hooks.hookMethod(
                method,
                object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.fakeLocationEnabled()) return
                        val itemView = param.args.getOrNull(1) as? View ?: return
                        val isLocation = synchronized(locationItemViews) {
                            itemView in locationItemViews
                        } || isLocationItem(itemView)
                        if (!isLocation) return
                        val context = (param.args.getOrNull(0) as? AdapterView<*>)?.context
                            ?: itemView.context
                        openPicker(context)
                        param.result = true
                    }
                },
            )
        }.onFailure {
            hookedLongClickClasses.remove(listenerClass)
            Log2.w("[$TAG] hook onItemLongClick failed: ${it.message}")
        }
    }

    private fun findLongClickMethod(clazz: Class<*>): Method? {
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            current.declaredMethods.firstOrNull { method ->
                method.name == "onItemLongClick" &&
                    method.parameterTypes.size == 4 &&
                    AdapterView::class.java.isAssignableFrom(method.parameterTypes[0]) &&
                    View::class.java.isAssignableFrom(method.parameterTypes[1]) &&
                    method.parameterTypes[2] == Int::class.javaPrimitiveType &&
                    method.parameterTypes[3] == Long::class.javaPrimitiveType
            }?.let { return it }
            current = current.superclass
        }
        return runCatching {
            clazz.getMethod(
                "onItemLongClick",
                AdapterView::class.java,
                View::class.java,
                Int::class.javaPrimitiveType,
                Long::class.javaPrimitiveType,
            )
        }.getOrNull()
    }

    fun isLocationItem(itemView: View): Boolean {
        if (isLocationTag(itemView.tag)) return true
        return hasLocationIcon(itemView)
    }

    private fun isLocationTag(tag: Any?): Boolean {
        if (tag == null) return false
        var current: Class<*>? = tag.javaClass
        while (current != null && current != Any::class.java) {
            for (field in current.declaredFields) {
                if (field.type != String::class.java) continue
                val value = runCatching {
                    field.isAccessible = true
                    field.get(tag) as? String
                }.getOrNull()
                if (value == LOCATION_ITEM_NAME) return true
            }
            current = current.superclass
        }
        return false
    }

    private fun hasLocationIcon(view: View): Boolean {
        if (view.visibility != View.VISIBLE) return false
        if (view is ImageView) {
            val resourceId = imageResourceId(view)
            if (resourceId != 0) {
                val name = runCatching {
                    view.resources.getResourceEntryName(resourceId)
                }.getOrNull()
                if (name == LOCATION_ICON_NAME) return true
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (hasLocationIcon(view.getChildAt(i))) return true
            }
        }
        return false
    }

    private fun imageResourceId(imageView: ImageView): Int {
        var current: Class<*>? = imageView.javaClass
        while (current != null && current != Any::class.java) {
            val field = current.declaredFields.firstOrNull {
                it.name == "mResource" && (it.type == Int::class.javaPrimitiveType || it.type == Integer::class.java)
            }
            if (field != null) {
                return runCatching {
                    field.isAccessible = true
                    field.getInt(imageView)
                }.getOrDefault(0)
            }
            current = current.superclass
        }
        return 0
    }

    fun openPicker(context: Context) {
        runCatching {
            val intent = Intent()
                .setClassName(Core.MODULE_PACKAGE, "com.stay.ui.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(Core.EXTRA_OPEN_FAKE_LOCATION, true)
            context.startActivity(intent)
        }.onFailure {
            Log2.w("[$TAG] open Stay picker failed: ${it.message}")
        }
    }

    private fun hookRedirectUi(loader: ClassLoader) {
        val redirectUi = runCatching {
            Class.forName("com.tencent.mm.plugin.location.ui.RedirectUI", false, loader)
        }.getOrNull()
        if (redirectUi == null) {
            Log2.w("[$TAG] RedirectUI not found")
            return
        }
        val onActivityResult = runCatching {
            redirectUi.getDeclaredMethod(
                "onActivityResult",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Intent::class.java,
            )
        }.getOrNull()
        if (onActivityResult == null) {
            Log2.w("[$TAG] RedirectUI.onActivityResult not found")
            return
        }

        runCatching {
            onActivityResult.isAccessible = true
            Hooks.hookMethod(
                onActivityResult,
                object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        val requestCode = param.args.getOrNull(0) as? Int ?: return
                        if (requestCode != LOCATION_REQUEST_CODE) return
                        val resultCode = param.args.getOrNull(1) as? Int ?: return
                        val data = param.args.getOrNull(2) as? Intent
                        if (resultCode != Activity.RESULT_OK || data == null) {
                            broadcastResult(null, null)
                            return
                        }
                        val locationIntent = runCatching {
                            data.getParcelableExtra<android.os.Parcelable>("KLocationIntent")
                        }.getOrNull()
                        val parsed = locationIntent?.let(::parseLocationIntent)
                        if (parsed == null) {
                            Log2.w("[$TAG] failed to parse KLocationIntent")
                            broadcastResult(null, null)
                        } else {
                            Log2.i("[$TAG] native picker result lat=${parsed.first} lng=${parsed.second}")
                            broadcastResult(parsed.first, parsed.second)
                        }
                    }
                },
            )
        }.onFailure {
            Log2.w("[$TAG] hook RedirectUI.onActivityResult failed: ${it.message}")
        }
    }

    private fun parseLocationIntent(locationIntent: Any): Pair<Float, Float>? {
        var current: Class<*>? = locationIntent.javaClass
        while (current != null && current != Any::class.java) {
            for (method in current.declaredMethods) {
                if (method.parameterTypes.isNotEmpty() || method.returnType != String::class.java) continue
                val text = runCatching {
                    method.isAccessible = true
                    method.invoke(locationIntent) as? String
                }.getOrNull() ?: continue
                val match = locationIntentRegex.find(text) ?: continue
                val lat = match.groupValues.getOrNull(1)?.toFloatOrNull() ?: continue
                val lng = match.groupValues.getOrNull(2)?.toFloatOrNull() ?: continue
                return lat to lng
            }
            current = current.superclass
        }
        return null
    }

    private fun broadcastResult(lat: Float?, lng: Float?) {
        runCatching {
            val intent = Intent(Core.ACTION_FAKE_LOCATION_RESULT)
                .setPackage(Core.MODULE_PACKAGE)
            if (lat != null && lng != null) {
                intent.putExtra(Core.EXTRA_FAKE_LOCATION_LAT, lat)
                intent.putExtra(Core.EXTRA_FAKE_LOCATION_LNG, lng)
            } else {
                intent.putExtra(Core.EXTRA_FAKE_LOCATION_CANCELLED, true)
            }
            Core.app?.sendBroadcast(intent)
        }.onFailure {
            Log2.w("[$TAG] broadcast result failed: ${it.message}")
        }
    }
}
