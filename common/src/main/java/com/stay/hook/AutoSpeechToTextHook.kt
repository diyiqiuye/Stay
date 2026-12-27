package com.stay.hook

import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.LinkedHashSet

object AutoSpeechToTextHook {

    private const val TAG = "AutoSpeechToText"
    private const val TYPE_VOICE = 34

    @Volatile
    private var installed = false

    private val processed = Collections.synchronizedSet(LinkedHashSet<Long>())

    fun install() {
        if (installed) return
        installed = true
        val bind = Symbols.chatItemBind ?: run {
            Log2.w("[$TAG] chat item bind method not resolved")
            return
        }
        runCatching {
            Hooks.hookMethod(bind, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (!Prefs.autoSpeechToTextEnabled()) return
                    runCatching { handle(param) }
                        .onFailure { Log2.d { "[$TAG] handle failed: ${it.message}" } }
                }
            })
            Log2.i(
                "[$TAG] installed transform=${Symbols.transformComponentClass?.name}, " +
                    "context=${Symbols.chattingContextClass?.name}, api=${Symbols.apiManagerGetApi?.name}, " +
                    "transformed=${Symbols.msgInfoIsTransformed?.name}, played=${Symbols.voiceMarkPlayed?.name}",
            )
        }.onFailure { Log2.w("[$TAG] hook failed: ${it.message}", it) }
    }

    private fun handle(param: HookParam) {
        val msg = MessageInfo.find(param.args.getOrNull(1), 2) ?: return
        if (msg.typeCode != TYPE_VOICE) return
        val id = msg.localId.takeIf { it > 0L } ?: msg.serverId
        if (id <= 0L) return

        val contextClass = Symbols.chattingContextClass ?: return
        val chattingContext = findFieldValue(param.thisObject, contextClass) ?: return
        val apiMethod = Symbols.apiManagerGetApi ?: return
        val apiManager = findFieldValue(chattingContext, apiMethod.declaringClass) ?: return
        val transformClass = Symbols.transformComponentClass ?: return
        val iface = transformClass.interfaces.firstOrNull() ?: return
        val api = runCatching { apiMethod.invoke(apiManager, iface) }.getOrNull() ?: return

        val getChatViewItem = allMethods(api.javaClass).firstOrNull { m ->
            m.parameterTypes.size == 1 &&
                (m.parameterTypes[0] == Long::class.javaPrimitiveType ||
                    m.parameterTypes[0] == java.lang.Long::class.java) &&
                m.returnType.name.startsWith("com.tencent.mm.ui.chatting.viewitems")
        } ?: return
        val item = runCatching { getChatViewItem.invoke(api, id) }.getOrNull() ?: return
        if (item.toString() != "NoTransform") return
        if (!markProcessed(id)) return

        runCatching {
            Symbols.voiceMarkPlayed?.let { m ->
                m.isAccessible = true
                m.invoke(null, msg.instance)
            }
        }
        val transformed = runCatching {
            Symbols.msgInfoIsTransformed?.let { m ->
                m.isAccessible = true
                m.invoke(msg.instance) as? Boolean
            }
        }.getOrNull()
        if (transformed == true) return

        val trigger = allMethods(api.javaClass).firstOrNull { m ->
            m.parameterTypes.size >= 2 &&
                m.parameterTypes[0].isAssignableFrom(msg.instance.javaClass) &&
                m.parameterTypes[1] == Boolean::class.javaPrimitiveType &&
                m.parameterTypes.drop(2).all { it == Int::class.javaPrimitiveType } &&
                m.returnType == Void.TYPE
        } ?: return
        val args = arrayOfNulls<Any?>(trigger.parameterCount)
        args[0] = msg.instance
        args[1] = false
        for (i in 2 until trigger.parameterCount) args[i] = if (i == 2) -1 else 0
        runCatching {
            trigger.isAccessible = true
            trigger.invoke(api, *args)
        }
    }

    private fun markProcessed(id: Long): Boolean = synchronized(processed) {
        if (!processed.add(id)) return false
        if (processed.size > 1000) {
            val iterator = processed.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            }
        }
        true
    }

    private fun findFieldValue(obj: Any?, type: Class<*>): Any? {
        if (obj == null) return null
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            for (field in c.declaredFields) {
                if (Modifier.isStatic(field.modifiers)) continue
                field.isAccessible = true
                val value = runCatching { field.get(obj) }.getOrNull() ?: continue
                if (type.isInstance(value)) return value
            }
            c = c.superclass
        }
        return null
    }

    private fun allMethods(clazz: Class<*>): List<Method> {
        val result = ArrayList<Method>()
        var c: Class<*>? = clazz
        while (c != null && c != Any::class.java) {
            result.addAll(c.declaredMethods)
            c = c.superclass
        }
        return result
    }
}
