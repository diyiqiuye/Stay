package com.stay.core

import android.content.SharedPreferences
import com.stay.StayApp

class BridgedPreferences(private val local: SharedPreferences) : SharedPreferences {

    override fun getAll(): MutableMap<String, *> = local.all

    override fun getString(key: String?, defValue: String?): String? = local.getString(key, defValue)

    override fun getStringSet(key: String?, defValues: Set<String>?): Set<String>? = local.getStringSet(key, defValues)

    override fun getInt(key: String?, defValue: Int): Int = local.getInt(key, defValue)

    override fun getLong(key: String?, defValue: Long): Long = local.getLong(key, defValue)

    override fun getFloat(key: String?, defValue: Float): Float = local.getFloat(key, defValue)

    override fun getBoolean(key: String?, defValue: Boolean): Boolean = local.getBoolean(key, defValue)

    override fun contains(key: String?): Boolean = local.contains(key)

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
    }

    override fun edit(): SharedPreferences.Editor = BridgedEditor(local)

    private class BridgedEditor(private val local: SharedPreferences) : SharedPreferences.Editor {
        private val puts = LinkedHashMap<String, Any>()
        private val removes = LinkedHashSet<String>()
        private var clearAll = false

        override fun putString(key: String?, value: String?): SharedPreferences.Editor {
            if (key == null) return this
            if (value == null) return remove(key)
            removes.remove(key)
            puts[key] = value
            return this
        }

        override fun putStringSet(key: String?, values: Set<String>?): SharedPreferences.Editor {
            if (key == null) return this
            if (values == null) return remove(key)
            removes.remove(key)
            puts[key] = values.toSet()
            return this
        }

        override fun putInt(key: String?, value: Int): SharedPreferences.Editor {
            if (key == null) return this
            removes.remove(key)
            puts[key] = value
            return this
        }

        override fun putLong(key: String?, value: Long): SharedPreferences.Editor {
            if (key == null) return this
            removes.remove(key)
            puts[key] = value
            return this
        }

        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor {
            if (key == null) return this
            removes.remove(key)
            puts[key] = value
            return this
        }

        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor {
            if (key == null) return this
            removes.remove(key)
            puts[key] = value
            return this
        }

        override fun remove(key: String?): SharedPreferences.Editor {
            if (key == null) return this
            puts.remove(key)
            removes.add(key)
            return this
        }

        override fun clear(): SharedPreferences.Editor {
            clearAll = true
            puts.clear()
            removes.clear()
            return this
        }

        override fun commit(): Boolean {
            val localOk = writeTo(local, true, remote = false)
            val remoteOk = StayApp.remotePreferences()?.let { writeTo(it, true, remote = true) } ?: true
            StayApp.notifyConfigChanged()
            return localOk && remoteOk
        }

        override fun apply() {
            writeTo(local, false, remote = false)
            StayApp.remotePreferences()?.let { writeTo(it, false, remote = true) }
            StayApp.notifyConfigChanged()
        }

        private fun writeTo(prefs: SharedPreferences, commit: Boolean, remote: Boolean): Boolean {
            val editor = prefs.edit()
            if (clearAll) editor.clear()
            removes.forEach { editor.remove(it) }
            puts.forEach { (key, value) ->
                when (value) {
                    is Boolean -> editor.putBoolean(key, value)
                    is String -> editor.putString(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Set<*> -> {
                        if (remote) editor.putString(key, Prefs.encodeRemoteValue(value) as String)
                        else editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                    }
                }
            }
            if (commit) return editor.commit()
            editor.apply()
            return true
        }
    }
}
