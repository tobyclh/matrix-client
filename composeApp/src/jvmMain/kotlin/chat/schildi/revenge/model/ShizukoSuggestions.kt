package chat.schildi.revenge.model

import chat.schildi.resources.toStringHolder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal fun isShizukoChat(owner: String, joined: Set<String>): Boolean =
    joined.size == 2 && owner in joined && "@shizuko:" + owner.substringAfter(':') in joined

internal data class ShizukoSuggestion(
    override val value: String,
    val detail: String,
    val insertion: String,
) : ComposerSuggestion {
    override val hint = detail.toStringHolder()
    override val shouldAppendSpace = true
    override val buildDraftEntity = null
    override val renderKey = "shizuko/$insertion"
}

private val commands = listOf(
    "panels" to "List Herdr projects and threads",
    "read" to "@thread · recent output",
    "prompt" to "@thread -- task · request approval",
    "pending" to "Unanswered conversations",
    "find" to "Search message text",
    "rooms" to "Find a chat by name",
    "context" to "Look up a Matrix event ID",
    "send" to "Room ID and message · preview",
    "reply" to "Event ID and reply · preview",
    "thread" to "Root event ID and reply · preview",
    "mail" to "Inbox for a date",
    "calendar" to "Events for a date",
    "vault" to "Find shared labels",
    "browser" to "Product URL · request approval",
    "hk" to "Ask local Qwen4",
    "new" to "Start fresh conversations",
    "help" to "Show command help",
).map { (name, hint) -> ShizukoSuggestion("/$name", hint, "!$name") }

internal fun shizukoCommands(token: String, start: Int): List<ShizukoSuggestion> =
    if (start == 0 && token.startsWith('/')) commands.filter { it.value.startsWith(token, ignoreCase = true) }
    else emptyList()

internal const val SHIZUKO_INDEX = "net.tobyclh.shizuko.threads"

@Serializable
internal data class ShizukoThread(val project: String, val thread: String,
    val ref: String = "", val machine: String = "", val status: String = "", val kind: String = "")

@Serializable
private data class ThreadIndex(val threads: List<ShizukoThread>)

internal fun parseShizukoIndex(raw: String): List<ShizukoThread> {
    if (raw.length > 100_000) return emptyList()
    return runCatching { Json.decodeFromString<ThreadIndex>(raw).threads }.getOrNull().orEmpty()
        .take(300).filter { row ->
            row.thread.isNotBlank() && row.thread.length <= 160 && row.project.length <= 200 &&
                !(row.project + row.thread + row.ref + row.machine + row.status).any { it.isISOControl() }
        }
}

internal fun shizukoThreads(token: String, rows: List<ShizukoThread>): List<ShizukoSuggestion> {
    val query = token.removePrefix("@")
    val names = rows.groupingBy { it.thread.lowercase() }.eachCount()
    val pairs = rows.groupingBy { it.project.lowercase() to it.thread.lowercase() }.eachCount()
    return rows.filter {
        it.project.contains(query, ignoreCase = true) || it.thread.contains(query, ignoreCase = true)
    }.mapNotNull { row ->
        if (pairs[row.project.lowercase() to row.thread.lowercase()] != 1) return@mapNotNull null
        val ref = if (names[row.thread.lowercase()] == 1) row.thread else "${row.project}/${row.thread}"
        ShizukoSuggestion("@${row.thread}", row.project, "@$ref")
    }.distinctBy { it.renderKey }
}

internal fun ShizukoSuggestion.insertAfter(prefix: String): String =
    if (insertion.startsWith("@") && prefix.trim().trimStart('!', '/') in listOf("prompt", "steer", "queue", "new")) "$insertion --"
    else insertion

internal const val HERDR_INDEX = "net.tobyclh.herdr.threads"

internal data class BotDirectory(val herdr: Boolean, val rows: List<ShizukoThread>)

internal fun isHerdrChat(owner: String, joined: Set<String>) =
    joined == setOf(owner, "@herdr:" + owner.substringAfter(':'))

private val herdrCommands = listOf(
    "pending" to "Waiting for you and completed turns",
    "working" to "Running agents across machines",
    "panels" to "Projects and live conversations",
    "usage" to "Weekly and short-term limits",
    "machines" to "Connection status",
    "new" to "@project -- name · open an empty Codex chat",
    "resume" to "@thread · reopen a saved conversation",
    "search" to "Search saved conversation titles",
    "progress" to "@thread · latest activity",
    "watch" to "@thread · live updates",
    "read" to "@thread · last answer",
    "prompt" to "@thread -- message",
    "steer" to "@thread -- steer now",
    "queue" to "@thread -- wait for idle",
    "dismiss" to "@thread · clear attention",
    "help" to "Herdr commands",
).map { (name, hint) -> ShizukoSuggestion("/$name", hint, "!$name") }

internal fun herdrCommands(token: String, start: Int) =
    herdrCommands.filter { start == 0 && it.value.startsWith(token, ignoreCase = true) }

internal fun herdrThreads(token: String, prefix: String, rows: List<ShizukoThread>): List<ShizukoSuggestion> {
    val cmd = prefix.trim().trimStart('!', '/').lowercase()
    val query = token.removePrefix("@")
    return rows.filter { row ->
        row.ref.isNotBlank() && (row.kind == "project" && cmd == "new" ||
            row.kind == "live" || row.kind == "saved" && cmd == "resume") &&
            listOf(row.thread, row.project, row.machine, row.ref).any { it.contains(query, ignoreCase = true) }
    }.sortedBy { if (cmd == "new" && it.kind == "project") 0 else 1 }.map {
        ShizukoSuggestion("@${it.thread}", listOf(it.project, it.machine, it.status)
            .filter(String::isNotBlank).joinToString(" · "), "@${it.ref}")
    }.distinctBy { it.renderKey }
}
