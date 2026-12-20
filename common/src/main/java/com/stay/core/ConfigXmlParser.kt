package com.stay.core

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

object ConfigXmlParser {

    fun parse(xml: String): Map<String, Any?> {
        val result = HashMap<String, Any?>()
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val tag = parser.name
                val key = parser.getAttributeValue(null, "name")
                if (key != null) {
                    when (tag) {
                        "boolean" -> result[key] = parser.getAttributeValue(null, "value") == "true"
                        "int" -> parser.getAttributeValue(null, "value")?.toIntOrNull()?.let { result[key] = it }
                        "long" -> parser.getAttributeValue(null, "value")?.toLongOrNull()?.let { result[key] = it }
                        "float" -> parser.getAttributeValue(null, "value")?.toFloatOrNull()?.let { result[key] = it }
                        "string" -> result[key] = parser.nextText()
                        "set" -> {
                            val values = HashSet<String>()
                            val startDepth = parser.depth
                            while (true) {
                                event = parser.next()
                                if (event == XmlPullParser.END_DOCUMENT) break
                                if (event == XmlPullParser.END_TAG && parser.depth == startDepth) break
                                if (event == XmlPullParser.START_TAG && parser.name == "string") {
                                    values.add(parser.nextText())
                                }
                            }
                            result[key] = values
                        }
                    }
                }
            }
            if (event == XmlPullParser.END_DOCUMENT) break
            event = parser.next()
        }
        return result
    }
}
