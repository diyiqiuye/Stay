package com.stay.dex

import java.lang.reflect.Constructor
import java.lang.reflect.Method

class Descriptor(text: String) {

    val declaringClass: String

    val name: String

    val sign: String

    init {
        val arrow = text.indexOf("->")
        require(arrow > 0) { "bad descriptor: $text" }
        val paren = text.indexOf('(', arrow)
        require(paren > arrow) { "bad descriptor: $text" }
        declaringClass = text.substring(0, arrow)
        name = text.substring(arrow + 2, paren)
        sign = text.substring(paren)
    }

    fun method(cl: ClassLoader): Method =
        com.stay.core.Refl.methodBySign(cl.loadClass(declaringClass), name, sign)
            ?: throw NoSuchMethodException(toString())

    fun constructor(cl: ClassLoader): Constructor<*> =
        com.stay.core.Refl.constructorBySign(cl.loadClass(declaringClass), sign)
            ?: throw NoSuchMethodException(toString())

    override fun toString(): String = "$declaringClass->$name$sign"

    companion object {
        fun of(className: String, methodName: String, methodSign: String): String =
            "$className->$methodName$methodSign"
    }
}
