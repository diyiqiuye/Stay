package com.stay.group

import com.stay.core.Log2
import com.stay.hook.Db

object GroupResolver {

    private const val CHATROOM = "@chatroom"

    private const val OFFICIALS = "('officialaccounts', 'service_officialaccounts')"

    private const val SYSTEM_ACCOUNTS =
        "('filehelper','qqmail','floatbottle','shakeapp','lbsapp','medianote','newsapp'," +
            "'facebookapp','qqfriend','masssendapp','feedsapp','voipapp','officialaccounts'," +
            "'service_officialaccounts','voicevoipapp','voiceinputapp','linkedinplugin'," +
            "'notifymessage','schedule_message','appbrandcustomerservicemsg'," +
            "'appbrand_notify_message','downloaderapp','opencustomerservicemsg','weixin'," +
            "'tmessage','qmessage','qqsync','fmessage','exhelper','weibo')"

    private const val FRIEND_PREDICATE =
        "r.type & 1 != 0 AND r.type & 32 = 0 AND r.verifyFlag & 8 = 0 " +
            "AND r.username NOT LIKE '%$CHATROOM' AND r.username NOT IN $SYSTEM_ACCOUNTS"

    private const val GROUP_PREDICATE = "r.username LIKE '%$CHATROOM'"

    private const val OFFICIAL_PREDICATE = "r.verifyFlag & 8 != 0"

    private const val SQL_MEMBERS_FRIENDS = "SELECT r.username AS username FROM rcontact r WHERE $FRIEND_PREDICATE"
    private const val SQL_MEMBERS_GROUPS = "SELECT r.username AS username FROM rcontact r WHERE $GROUP_PREDICATE"
    private const val SQL_MEMBERS_OFFICIALS = "SELECT r.username AS username FROM rcontact r WHERE $OFFICIAL_PREDICATE"

    private const val SQL_ALL_FRIENDS =
        "SELECT r.username AS username, r.conRemark AS remark, r.nickname AS nickname " +
            "FROM rcontact r WHERE $FRIEND_PREDICATE"

    private const val SQL_ALL_GROUPS =
        "SELECT r.username AS username, r.conRemark AS remark, r.nickname AS nickname " +
            "FROM rcontact r WHERE $GROUP_PREDICATE"

    private const val SQL_UNREAD =
        "SELECT username FROM rconversation WHERE unReadCount > 0 OR unReadMuteCount > 0"

    fun isOfficial(username: String): Boolean =
        username == "officialaccounts" || username == "service_officialaccounts" ||
            (username.startsWith("gh_") && !username.endsWith("@app"))

    fun isChatRoom(username: String): Boolean = username.endsWith(CHATROOM)

    fun membersOf(group: ConversationGroup): Set<String> = when (group.type) {
        GroupType.MANUAL -> group.members.toSet()
        GroupType.PRESET_UNREAD -> query(SQL_UNREAD)
        GroupType.PRESET_GROUPS -> query(SQL_MEMBERS_GROUPS)
        GroupType.PRESET_FRIENDS -> query(SQL_MEMBERS_FRIENDS)
        GroupType.PRESET_OFFICIALS -> query(SQL_MEMBERS_OFFICIALS)
        GroupType.SQL -> querySqlRule(group)
    }

    private fun query(sql: String): Set<String> =
        runCatching { Db.queryStrings(sql) }.getOrElse {
            Log2.d { "分组查询失败：${it.message}" }
            emptySet()
        }.toSet()

    private fun querySqlRule(group: ConversationGroup): Set<String> {
        val select = group.selectFields.ifBlank { "r.username" }
        val where = group.whereClause.ifBlank { "1=1" }
        val sql = "SELECT $select FROM rcontact r " +
            "LEFT JOIN img_flag i ON r.username = i.username " +
            "LEFT JOIN rconversation c ON r.username = c.username WHERE $where"
        return runCatching {
            Db.queryRows(sql).mapNotNull { row ->
                row["username"]?.takeIf { it.isNotBlank() } ?: row.values.firstOrNull()?.takeIf { it.isNotBlank() }
            }
        }.getOrElse {
            Log2.w("SQL 分组查询失败（${group.id}）：${it.message}")
            emptySet()
        }.toSet()
    }

    data class Unread(val normal: Long = 0, val muted: Boolean = false) {
        val hasAny: Boolean get() = normal > 0 || muted
    }

    private const val SQL_UNREAD_BASE =
        "SELECT c.username, c.unReadCount, c.unReadMuteCount, r.type, r.lvbuff, c.attrflag " +
            "FROM rconversation c LEFT JOIN rcontact r ON r.username = c.username " +
            "WHERE (c.unReadCount > 0 OR c.unReadMuteCount > 0)"

    private const val SQL_UNREAD_CONTAINERS = SQL_UNREAD_BASE +
        " AND (c.parentRef IS NULL OR c.parentRef NOT IN $OFFICIALS)" +
        " AND (c.username IN $OFFICIALS OR NOT EXISTS " +
        "(SELECT 1 FROM rconversation child WHERE child.parentRef = c.username))"

    fun unreadByUsername(): Map<String, Unread> {
        runCatching { readUnread(SQL_UNREAD_CONTAINERS) }.getOrNull()?.let { return it }
        runCatching { readUnread(SQL_UNREAD_BASE) }.getOrNull()?.let { return it }
        Log2.d { "未读查询没有可用通道" }
        return emptyMap()
    }

    private fun readUnread(sql: String): Map<String, Unread>? =
        Db.withQuery(sql) { c ->
            val out = HashMap<String, Unread>()
            while (c.moveToNext()) {
                val username = c.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                val unreadCount = c.getLong(1).coerceAtLeast(0)
                val muteCount = c.getLong(2)
                val type = if (c.isNull(3)) 0 else c.getInt(3)
                val lvbuff = if (c.isNull(4)) null else c.getBlob(4)
                val attrflag = if (c.isNull(5)) 0 else c.getInt(5)

                val muted = if (isChatRoom(username)) parseChatRoomNotify(lvbuff) == 0
                else (type and 512) != 0

                val state = if (username == "officialaccounts" || username == "service_officialaccounts") {

                    Unread(normal = 0, muted = officialShowsDot(username, unreadCount, muteCount, attrflag))
                } else {
                    Unread(
                        normal = if (muted) 0 else unreadCount,
                        muted = muteCount > 0 || (muted && unreadCount > 0),
                    )
                }
                if (state.hasAny) out[username] = state
            }
            out
        }

    private fun officialShowsDot(username: String, unreadCount: Long, muteCount: Long, flags: Int): Boolean =
        when {
            unreadCount == 0L -> muteCount > 0 && flags and (8388608 or 2097152) != 0
            username == "officialaccounts" ->
                flags and (16 or 64) != 0 && !(flags and 64 != 0 && flags and 2048 != 0)
            else -> flags and (512 or 1024 or 32768) != 0
        }

    private fun parseChatRoomNotify(lvbuff: ByteArray?): Int? {
        if (lvbuff == null || lvbuff.size < 2 || lvbuff[0].toInt() != 0x7B) return null
        return runCatching {
            val buf = java.nio.ByteBuffer.wrap(lvbuff).order(java.nio.ByteOrder.BIG_ENDIAN)
            buf.position(1)
            fun skipStr() {
                val len = buf.short.toInt() and 0xFFFF
                buf.position(buf.position() + len)
            }
            buf.int; buf.int; skipStr(); buf.long; buf.int; skipStr(); skipStr()
            buf.int; buf.int; skipStr(); skipStr()
            buf.int
        }.getOrNull()
    }

    fun unreadFor(
        groups: List<ConversationGroup>,
        unread: Map<String, Unread>,
        includeOfficial: Boolean,
    ): Map<String, Unread> {
        val visible = if (includeOfficial) unread else unread.filterKeys { !isOfficial(it) }
        return groups.associate { group ->
            val members: Set<String> = when {
                group.isAll -> visible.keys
                group.type == GroupType.MANUAL -> group.members.toSet()
                group.type == GroupType.SQL -> membersOf(group)
                else -> visible.keys.filter { belongsByType(group.type, it) }.toSet()
            }
            var normal = 0L
            var muted = false
            for (username in members) {
                val u = visible[username] ?: continue
                normal += u.normal
                muted = muted || u.muted
            }
            group.id to Unread(normal, muted)
        }
    }

    private fun belongsByType(type: GroupType, username: String): Boolean = when (type) {
        GroupType.PRESET_UNREAD -> true
        GroupType.PRESET_GROUPS -> isChatRoom(username)
        GroupType.PRESET_FRIENDS -> !isChatRoom(username) && !isOfficial(username)
        GroupType.PRESET_OFFICIALS -> isOfficial(username)
        else -> false
    }

    data class ConversationRow(val username: String, val display: String)

    enum class MemberGroup(val label: String) {
        FRIENDS("好友"),
        GROUPS("群聊"),
        OFFICIALS("公众号"),
    }

    fun categoryOf(username: String): MemberGroup = when {
        isChatRoom(username) -> MemberGroup.GROUPS
        isOfficial(username) -> MemberGroup.OFFICIALS
        else -> MemberGroup.FRIENDS
    }

    private const val COLS = "c.username AS username, r.conRemark AS remark, r.nickname AS nickname"

    private const val SQL_CAT_FRIENDS =
        "SELECT $COLS FROM rconversation c LEFT JOIN rcontact r ON r.username = c.username " +
            "WHERE c.username NOT LIKE '%$CHATROOM' AND substr(c.username,1,3) <> 'gh_' " +
            "AND c.username NOT IN $OFFICIALS AND c.username NOT IN $SYSTEM_ACCOUNTS"

    private const val SQL_CAT_GROUPS =
        "SELECT c.username AS username, r.conRemark AS remark, " +
            "CASE WHEN r.nickname IS NOT NULL AND r.nickname <> '' THEN r.nickname " +
            "ELSE ch.displayname END AS nickname " +
            "FROM rconversation c LEFT JOIN rcontact r ON r.username = c.username " +
            "LEFT JOIN chatroom ch ON ch.chatroomname = c.username " +
            "WHERE c.username LIKE '%$CHATROOM'"

    private const val SQL_CAT_GROUPS_PLAIN =
        "SELECT $COLS FROM rconversation c LEFT JOIN rcontact r ON r.username = c.username " +
            "WHERE c.username LIKE '%$CHATROOM'"

    private const val SQL_CAT_OFFICIALS =
        "SELECT $COLS FROM rconversation c LEFT JOIN rcontact r ON r.username = c.username " +
            "WHERE substr(c.username,1,3) = 'gh_' OR c.username IN $OFFICIALS"

    fun membersOfCategory(kind: MemberGroup): List<ConversationRow> {

        val live = ConversationGroupHook.adapterUsernames()
        if (live.isEmpty()) return dbCategoryRows(kind)
        return displayNamesFor(live.filter { inCategory(kind, it) }.toSet())
    }

    fun allFriends(): List<ConversationRow> = rowsOf(SQL_ALL_FRIENDS)

    fun allBlockTargets(): List<ConversationRow> = (allFriends() + rowsOf(SQL_ALL_GROUPS))
        .distinctBy { it.username }
        .sortedBy { it.display }

    private fun inCategory(kind: MemberGroup, username: String): Boolean = when (kind) {
        MemberGroup.FRIENDS -> !isChatRoom(username) && !isOfficial(username) && !isSystemAccount(username)
        MemberGroup.GROUPS -> isChatRoom(username)
        MemberGroup.OFFICIALS -> isOfficial(username)
    }

    private fun dbCategoryRows(kind: MemberGroup): List<ConversationRow> = when (kind) {
        MemberGroup.FRIENDS -> rowsOf(SQL_CAT_FRIENDS)

        MemberGroup.GROUPS -> rowsOf(SQL_CAT_GROUPS).ifEmpty { rowsOf(SQL_CAT_GROUPS_PLAIN) }
        MemberGroup.OFFICIALS -> rowsOf(SQL_CAT_OFFICIALS)
    }

    private fun displayNamesFor(usernames: Set<String>): List<ConversationRow> {
        if (usernames.isEmpty()) return emptyList()
        val display = HashMap<String, String>(usernames.size)
        usernames.chunked(400).forEach { chunk ->
            val list = chunk.joinToString(",") { "'" + it.replace("'", "''") + "'" }
            val rows = runCatching {
                Db.queryRows(
                    "SELECT r.username AS username, r.conRemark AS remark, " +
                        "CASE WHEN r.nickname IS NOT NULL AND r.nickname <> '' THEN r.nickname " +
                        "ELSE ch.displayname END AS nickname " +
                        "FROM rcontact r LEFT JOIN chatroom ch ON ch.chatroomname = r.username " +
                        "WHERE r.username IN ($list)"
                )
            }.getOrElse { error ->
                Log2.d { "chatroom 表不可用，退回普通查询：${error.message}" }
                runCatching {
                    Db.queryRows(
                        "SELECT r.username AS username, r.conRemark AS remark, r.nickname AS nickname " +
                            "FROM rcontact r WHERE r.username IN ($list)"
                    )
                }.getOrDefault(emptyList())
            }
            rows.forEach rowLoop@ { row ->
                val username = row["username"]?.takeIf { it.isNotBlank() } ?: return@rowLoop
                display[username] = listOf(row["remark"].orEmpty(), row["nickname"].orEmpty())
                    .firstOrNull { it.isNotBlank() } ?: username
            }
        }
        return usernames.map { ConversationRow(it, display[it] ?: it) }
            .sortedBy { it.display }
    }

    private fun rowsOf(sql: String): List<ConversationRow> {
        val rows = runCatching { Db.queryRows(sql) }.getOrElse {
            Log2.d { "成员清单查询失败：${it.message}" }
            return emptyList()
        }
        return rows.mapNotNull { row ->
            val username = row["username"]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val display = listOf(row["remark"].orEmpty(), row["nickname"].orEmpty())
                .firstOrNull { it.isNotBlank() } ?: username
            ConversationRow(username, display)
        }.distinctBy { it.username }.sortedBy { it.display }
    }

    private val SYSTEM_ACCOUNT_SET: Set<String> =
        SYSTEM_ACCOUNTS.trim('(', ')').split(',').map { it.trim().trim('\'') }.toSet()

    fun isSystemAccount(username: String): Boolean = username in SYSTEM_ACCOUNT_SET
}
