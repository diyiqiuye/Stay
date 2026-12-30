package com.stay.hook

import android.app.Activity
import android.content.Intent
import android.util.Xml
import android.widget.ImageView
import com.stay.core.Log2
import java.io.StringReader
import java.util.Locale
import org.xmlpull.v1.XmlPullParser

internal data class StayOfficialArticle(
    val title: String,
    val url: String,
    val digest: String,
    val coverUrl: String,
    val showType: Int,
    val pubTimeMs: Long,
)

internal data class StayOfficialCard(
    val username: String,
    val name: String,
    val timeMs: Long,
    val articles: List<StayOfficialArticle>,
)

internal object StayOfficialData {

    private const val TAG = "StayOfficialData"

    private data class RawArticle(
        var title: String = "",
        var url: String = "",
        var digest: String = "",
        var cover: String = "",
        var cover235: String = "",
        var cover169: String = "",
        var showType: Int = 0,
        var pubTimeMs: Long = 0L,
    )

    fun load(adapter: Any, context: Activity): List<StayOfficialCard> {
        invokeNoArg(adapter, "q")
        val count = (invokeNoArg(adapter, "getCount") as? Number)?.toInt() ?: 0
        if (count <= 0) return emptyList()
        val raw = ArrayList<StayOfficialCard>(count)
        for (i in 0 until count) {
            val card = runCatching {
                val obj = adapter.javaClass.getMethod("getItem", Int::class.javaPrimitiveType)
                    .invoke(adapter, i) ?: return@runCatching null
                val username = invokeNoArg(obj, "e1") as? String ?: fieldString(obj, "field_username")
                if (username.isNullOrBlank()) return@runCatching null
                if (username == "service_officialaccounts" || username == "officialaccounts") {
                    return@runCatching null
                }
                val timeMs = (invokeNoArg(obj, "w0") as? Number)?.toLong() ?: 0L
                val content = invokeNoArg(obj, "j") as? String ?: ""
                val digest = invokeNoArg(obj, "y0") as? String ?: ""
                val articles = parseArticles(content, digest)
                if (articles.isEmpty()) return@runCatching null
                StayOfficialCard(
                    username = username,
                    name = username,
                    timeMs = timeMs,
                    articles = articles,
                )
            }.getOrNull()
            if (card != null) raw.add(card)
        }
        if (raw.isEmpty()) return emptyList()
        val names = loadNames(raw.map { it.username })
        val merged = LinkedHashMap<String, StayOfficialCard>()
        for (card in raw) {
            val name = names[card.username]?.takeIf { it.isNotBlank() } ?: card.username
            val next = card.copy(name = name)
            val old = merged[card.username]
            if (old == null || next.timeMs > old.timeMs) merged[card.username] = next
        }
        return merged.values.sortedWith(
            compareByDescending<StayOfficialCard> { it.timeMs }.thenBy { it.username },
        )
    }

    private fun parseArticles(content: String, digest: String): List<StayOfficialArticle> {
        val source = content.ifBlank { digest }
        val start = source.indexOf('<')
        if (start < 0) return fallbackArticle("", digest)
        val xml = source.substring(start)
        val items = ArrayList<RawArticle>()
        var appTitle = ""
        var appUrl = ""
        var appDes = ""
        var appThumb = ""
        var appType = 0
        var appId = ""
        var inAppmsg = false
        var appmsgDepth = -1
        var inReader = false
        var itemDepth = -1
        var itemTag = ""
        var currentItem: RawArticle? = null
        var captureField: String? = null
        val capture = StringBuilder()
        val stack = ArrayList<String>()
        runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xml))
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name.orEmpty()
                        stack.add(name)
                        val parent = if (stack.size >= 2) stack[stack.size - 2] else ""
                        if (name.equals("appmsg", ignoreCase = true)) {
                            inAppmsg = true
                            appmsgDepth = stack.size
                            appId = parser.getAttributeValue(null, "appid").orEmpty()
                        }
                        if (inAppmsg && stack.size == appmsgDepth + 1) {
                            if (name in APP_FIELDS) {
                                captureField = "app:$name"
                                capture.setLength(0)
                            }
                        }
                        if (name.equals("mmreader", ignoreCase = true)) inReader = true
                        if (inReader && parent.equals("category", ignoreCase = true) &&
                            name.startsWith("item", ignoreCase = true)
                        ) {
                            currentItem = RawArticle()
                            itemDepth = stack.size
                            itemTag = name
                        } else if (currentItem != null && stack.size == itemDepth + 1 && name in ITEM_FIELDS) {
                            captureField = "item:$name"
                            capture.setLength(0)
                        }
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                        if (captureField != null) capture.append(parser.text.orEmpty())
                    }
                    XmlPullParser.END_TAG -> {
                        val name = parser.name.orEmpty()
                        val field = captureField
                        if (field != null) {
                            val expected = field.substringAfter(":")
                            val matched = if (field.startsWith("app:")) {
                                stack.size == appmsgDepth + 1 && name == expected
                            } else {
                                stack.size == itemDepth + 1 && name == expected
                            }
                            if (matched) {
                                val value = capture.toString().trim()
                                if (field.startsWith("app:")) {
                                    when (expected) {
                                        "title" -> appTitle = value
                                        "url" -> appUrl = value
                                        "des" -> appDes = value
                                        "thumburl" -> appThumb = value
                                        "type" -> appType = value.toIntOrNull() ?: 0
                                    }
                                } else {
                                    val item = currentItem
                                    if (item != null) {
                                        when (expected) {
                                            "title" -> item.title = value
                                            "url" -> item.url = value
                                            "digest" -> item.digest = value
                                            "cover" -> item.cover = value
                                            "cover_235_1" -> item.cover235 = value
                                            "cover_16_9" -> item.cover169 = value
                                            "itemshowtype" -> item.showType = value.toIntOrNull() ?: 0
                                            "pub_time" -> item.pubTimeMs = value.toLongOrNull() ?: 0L
                                        }
                                    }
                                }
                                captureField = null
                            }
                        }
                        val item = currentItem
                        if (item != null && stack.size == itemDepth && name == itemTag) {
                            items.add(item)
                            currentItem = null
                            itemDepth = -1
                        }
                        if (name.equals("mmreader", ignoreCase = true)) inReader = false
                        if (name.equals("appmsg", ignoreCase = true) && stack.size == appmsgDepth) {
                            inAppmsg = false
                            appmsgDepth = -1
                        }
                        if (stack.isNotEmpty()) stack.removeAt(stack.size - 1)
                    }
                }
                event = parser.next()
            }
        }.onFailure { Log2.w("[$TAG] 解析消息失败：${it.message}") }

        if (items.isNotEmpty()) {
            val parsed = items.mapNotNull { item ->
                if (item.showType == 5) return@mapNotNull null
                val c235 = item.cover235.ifBlank { item.cover }
                val c169 = item.cover169.ifBlank { c235 }
                val cover = if (item.showType == 5 || item.showType == 8) c169 else c235
                val title = item.title.trim()
                val url = normalizeUrl(item.url)
                if (title.isBlank() && url.isBlank()) return@mapNotNull null
                StayOfficialArticle(
                    title = title,
                    url = url,
                    digest = decodeText(item.digest),
                    coverUrl = normalizeUrl(cover),
                    showType = item.showType,
                    pubTimeMs = item.pubTimeMs,
                )
            }
            return parsed
        }
        val cover = normalizeUrl(appThumb)
        val url = normalizeUrl(appUrl)
        val title = decodeText(appTitle).ifBlank { decodeText(stripHtml(appDes)).take(80) }
        if (title.isNotBlank() || url.isNotBlank()) {
            return listOf(
                StayOfficialArticle(
                    title = title,
                    url = url,
                    digest = decodeText(stripHtml(appDes)),
                    coverUrl = cover,
                    showType = appType,
                    pubTimeMs = 0L,
                ),
            )
        }
        return fallbackArticle(appId, digest)
    }

    private fun fallbackArticle(appId: String, digest: String): List<StayOfficialArticle> {
        val text = decodeText(stripHtml(digest)).trim()
        if (text.isBlank()) return emptyList()
        return listOf(
            StayOfficialArticle(
                title = text.take(80),
                url = "",
                digest = text,
                coverUrl = "",
                showType = 0,
                pubTimeMs = 0L,
            ),
        )
    }

    private val APP_FIELDS = setOf("title", "url", "des", "thumburl", "type")
    private val ITEM_FIELDS = setOf(
        "title", "url", "digest", "cover", "cover_235_1", "cover_16_9", "itemshowtype", "pub_time",
    )
    private val TAG_HTML = Regex("(?is)<[^>]+>")
    private val HREF = Regex("(?i)href\\s*=\\s*[\"']([^\"']+)[\"']")

    private fun normalizeUrl(url: String): String {
        val value = decodeText(url.trim())
        val lower = value.lowercase(Locale.ROOT)
        return if (lower.startsWith("http://") || lower.startsWith("https://")) value else ""
    }

    private fun stripHtml(value: String): String = TAG_HTML.replace(value, " ")

    private fun decodeText(value: String): String =
        value.replace("&amp;", "&")
            .replace("&#38;", "&")
            .replace("&quot;", "\"")
            .replace("&#34;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")

    private fun loadNames(usernames: List<String>): Map<String, String> {
        if (usernames.isEmpty() || !Db.ready() || !Db.databaseReady()) return emptyMap()
        val result = HashMap<String, String>()
        usernames.distinct().chunked(300).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val rows = runCatching {
                Db.queryRows(
                    "SELECT username, conRemark, nickname FROM rcontact WHERE username IN ($placeholders)",
                    chunk.toTypedArray(),
                )
            }.getOrDefault(emptyList())
            rows.forEach { row ->
                val username = row["username"]?.takeIf { it.isNotBlank() } ?: return@forEach
                val remark = row["conRemark"].orEmpty().trim()
                val nickname = row["nickname"].orEmpty().trim()
                val display = remark.ifBlank { nickname }
                if (display.isNotBlank()) result[username] = display
            }
        }
        return result
    }

    private fun invokeNoArg(target: Any, name: String): Any? = runCatching {
        val method = target.javaClass.getMethod(name)
        method.isAccessible = true
        method.invoke(target)
    }.getOrNull()

    private fun fieldString(target: Any, name: String): String? = runCatching {
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        field.get(target) as? String
    }.getOrNull()

    fun openArticle(activity: Activity, card: StayOfficialCard, article: StayOfficialArticle): Boolean {
        if (article.url.isBlank()) return openAccountConversation(activity, card)
        val intent = Intent().apply {
            setClassName("com.tencent.mm", "com.tencent.mm.plugin.webview.ui.tools.WebViewUI")
            putExtra("rawUrl", article.url)
            putExtra("shortUrl", article.url)
            putExtra("webpageTitle", article.title)
            putExtra("geta8key_scene", 1)
            putExtra("geta8key_username", currentUsername().ifBlank { card.username })
            putExtra("from_scence", 2)
            putExtra("KOpenArticleSceneFromScene", 287)
            putExtra("srcUsername", card.username)
            putExtra("srcDisplayname", card.name)
            putExtra("msgUsername", card.username)
            putExtra("preUsername", card.username)
            putExtra("preChatName", card.username)
            putExtra("preChatTYPE", 1)
            putExtra("key_enable_teen_mode_check", true)
            putExtra("key_enable_fts_quick", true)
        }
        return runCatching {
            activity.startActivity(intent)
            true
        }.getOrElse {
            Log2.w("[$TAG] 打开文章失败：${it.message}")
            openAccountConversation(activity, card)
        }
    }

    fun openProfile(activity: Activity, card: StayOfficialCard): Boolean {
        val intent = Intent().apply {
            setClassName("com.tencent.mm", "com.tencent.mm.plugin.profile.ui.ContactInfoUI")
            putExtra("Contact_User", card.username)
            putExtra("Contact_Nick", card.name)
            putExtra("force_get_contact", true)
            putExtra("key_use_new_contact_profile", true)
            putExtra("Contact_Scene", 251)
            putExtra("KOpenArticleSceneFromScene", 126)
        }
        return runCatching {
            activity.startActivity(intent)
            true
        }.getOrElse {
            Log2.w("[$TAG] 打开公众号资料失败：${it.message}")
            openAccountConversation(activity, card)
        }
    }

    private fun openAccountConversation(activity: Activity, card: StayOfficialCard): Boolean {
        val intent = Intent().apply {
            setClassName("com.tencent.mm", "com.tencent.mm.ui.chatting.ChattingUI")
            putExtra("Chat_User", card.username)
            putExtra("finish_direct", true)
            putExtra("biz_click_item_unread_count", 0)
            putExtra("biz_click_item_position", 1)
            putExtra("KOpenArticleSceneFromScene", 287)
            putExtra("specific_chat_from_scene", 14)
        }
        return runCatching {
            activity.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun currentUsername(): String = runCatching {
        val cls = Class.forName("o61.z1")
        val method = cls.getMethod("u")
        method.invoke(null) as? String
    }.getOrNull().orEmpty()

    fun loadAvatar(imageView: ImageView, username: String) {
        imageView.setImageDrawable(null)
        val ok = runCatching {
            val loader = imageView.context.classLoader
            val n0 = Class.forName("dn5.n0", false, loader)
            val zClass = Class.forName("qw.z", false, loader)
            val holder = n0.getMethod("c", Class::class.java).invoke(null, zClass)
            val method = zClass.getMethod("Yj", ImageView::class.java, String::class.java)
            method.isAccessible = true
            method.invoke(holder, imageView, username)
            true
        }.getOrDefault(false)
        if (ok) return
        runCatching {
            val cls = Class.forName("com.tencent.mm.pluginsdk.ui.u", false, imageView.context.classLoader)
            val method = cls.getMethod(
                "b",
                ImageView::class.java,
                String::class.java,
                Float::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
            )
            method.isAccessible = true
            method.invoke(null, imageView, username, 0.5f, false)
        }.onFailure { Log2.w("[$TAG] 加载头像失败：${it.message}") }
    }
}
