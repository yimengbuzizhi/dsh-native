package xin.dshaa.core.session

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import xin.dshaa.core.model.SessionEvent

/**
 * [SessionSession] 的不可变事件快照：(数组引用, 长度)。
 *
 * 追加只写长度之外的槽位、扩容换新数组，所以同一个视图永远看到同一段前缀；
 * 读端拿到它之后不会因为后续追加而抛 ConcurrentModificationException。
 */
internal class EventsView(
    private val items: Array<Any?>,
    override val size: Int,
) : AbstractList<SessionEvent>(), RandomAccess {
    override fun get(index: Int): SessionEvent {
        if (index < 0 || index >= size) throw IndexOutOfBoundsException("index=$index size=$size")
        @Suppress("UNCHECKED_CAST")
        return items[index] as SessionEvent
    }
}

/** `tool/result` 事件对应的 toolCallId；其他事件返回 null。 */
internal fun toolResultCallId(event: SessionEvent): String? {
    if (event.type != "tool/result") return null
    val message = (event.data as? JsonObject)?.get("message") as? JsonObject ?: return null
    return (message["toolCallId"] as? JsonPrimitive)?.contentOrNull
}

/**
 * 全局追加流上限：同时只保留最近写过的 [MAX_OPEN] 个会话文件句柄。
 *
 * 会话对象经常被临时 load 出来写一条（重命名、备份、子代理结算），不设上限就会泄漏 fd。
 * 回收只调用 [SessionSession.releaseStream]（不拿会话锁），避免与正在写入的线程互相等待。
 */
internal object SessionStreams {
    const val MAX_OPEN = 12

    private val open = object : LinkedHashMap<SessionSession, Unit>(16, 0.75f, true) {}

    fun touch(session: SessionSession) {
        val evicted = ArrayList<SessionSession>(1)
        synchronized(open) {
            open[session] = Unit
            while (open.size > MAX_OPEN) {
                val eldest = open.keys.first()
                open.remove(eldest)
                evicted += eldest
            }
        }
        evicted.forEach { it.releaseStream() }
    }

    fun forget(session: SessionSession) {
        synchronized(open) { open.remove(session) }
    }

    /** 目录即将被移动或删除（回收站/彻底删除）时，关闭其下所有已缓存的追加流。 */
    fun closeUnder(dir: java.io.File) {
        val prefix = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
        val toClose = ArrayList<SessionSession>()
        synchronized(open) {
            val it = open.keys.iterator()
            while (it.hasNext()) {
                val session = it.next()
                val path = runCatching { session.file.canonicalPath }.getOrElse { session.file.absolutePath }
                if (path == prefix || path.startsWith(prefix + java.io.File.separator)) {
                    toClose += session
                    it.remove()
                }
            }
        }
        toClose.forEach { it.releaseStream() }
    }
}
