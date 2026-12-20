package com.stay.core

import java.io.File

object Refl {

    fun loadClass(loader: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, loader) }.getOrNull()

    fun typeName(c: Class<*>): String = when {
        c == Void.TYPE -> "V"
        c == java.lang.Boolean.TYPE -> "Z"
        c == java.lang.Byte.TYPE -> "B"
        c == Character.TYPE -> "C"
        c == java.lang.Short.TYPE -> "S"
        c == Integer.TYPE -> "I"
        c == java.lang.Long.TYPE -> "J"
        c == java.lang.Float.TYPE -> "F"
        c == java.lang.Double.TYPE -> "D"
        c.isArray -> "[" + typeName(c.componentType)
        else -> "L" + c.name.replace('.', '/') + ";"
    }

    fun sign(types: Array<Class<*>>, ret: Class<*>): String =
        "(" + types.joinToString("") { typeName(it) } + ")" + typeName(ret)

    fun signOf(m: java.lang.reflect.Method): String = sign(m.parameterTypes, m.returnType)

    fun signOf(c: java.lang.reflect.Constructor<*>): String =
        "(" + c.parameterTypes.joinToString("") { typeName(it) } + ")V"

    fun methodBySign(clazz: Class<*>, name: String, methodSign: String): java.lang.reflect.Method? =
        clazz.declaredMethods.firstOrNull { it.name == name && signOf(it) == methodSign }
            ?: clazz.declaredMethods.firstOrNull { it.name == name && it.parameterTypes.size == paramCount(methodSign) }

    fun constructorBySign(clazz: Class<*>, ctorSign: String): java.lang.reflect.Constructor<*>? =
        clazz.declaredConstructors.firstOrNull { signOf(it) == ctorSign }
            ?: clazz.declaredConstructors.firstOrNull { it.parameterTypes.size == paramCount(ctorSign) }

    fun paramCount(sign: String): Int {
        val inside = sign.substringAfter('(', "").substringBeforeLast(')')
        var i = 0
        var count = 0
        while (i < inside.length) {
            when (inside[i]) {
                '[' -> i++
                'L' -> {
                    count++; i = inside.indexOf(';', i) + 1
                }
                else -> {
                    count++; i++
                }
            }
        }
        return count
    }

    fun field(obj: Any, name: String): Any? {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            val f = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                f.isAccessible = true
                return runCatching { f.get(obj) }.getOrNull()
            }
            c = c.superclass
        }
        return null
    }

    fun longField(obj: Any, name: String): Long =
        when (val v = field(obj, name)) {
            is Long -> v
            is Number -> v.toLong()
            else -> 0L
        }

    fun intField(obj: Any, name: String): Int =
        when (val v = field(obj, name)) {
            is Int -> v
            is Number -> v.toInt()
            else -> 0
        }

    fun stringField(obj: Any, name: String): String? = field(obj, name) as? String

    fun firstFieldOfType(obj: Any, predicate: (Class<*>) -> Boolean): Any? {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (predicate(f.type)) {
                    f.isAccessible = true
                    return runCatching { f.get(obj) }.getOrNull()
                }
            }
            c = c.superclass
        }
        return null
    }

    fun listFilesRecursively(dir: File): List<File> =
        dir.listFiles()?.flatMap { if (it.isDirectory) listFilesRecursively(it) else listOf(it) } ?: emptyList()
}
