package app.stash.eval

import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import app.stash.ask.AnswerWriter
import app.stash.ask.AskEngine
import app.stash.ask.AskResult
import app.stash.ask.Lookups
import app.stash.data.Act
import app.stash.data.CaptureEntity
import app.stash.data.Clock
import app.stash.data.EarlierNotes
import app.stash.data.EarlierRules
import app.stash.data.EarlierSorting
import app.stash.data.ExtractState
import app.stash.data.ExtractionStatus
import app.stash.data.MemoryCaptureIdList
import app.stash.data.MemoryEarlierRunStore
import app.stash.data.Migrations
import app.stash.data.PlaceFrom
import app.stash.data.RecordEntity
import app.stash.data.Repository
import app.stash.data.StashDatabase
import app.stash.data.Store
import app.stash.data.TaskState
import app.stash.domain.CloseSetting
import app.stash.domain.FilerShape
import app.stash.domain.MemorySpendStore
import app.stash.domain.ModelUsage
import app.stash.domain.OutboundGate
import app.stash.domain.RecordKind
import app.stash.domain.SpendGuard
import app.stash.model.FilerScript
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.UrlConnectionPoster
import app.stash.model.hosted.anthropic.AnthropicApi
import app.stash.model.hosted.anthropic.AnthropicFiler
import app.stash.model.rules.RulesExtractor
import app.stash.pipeline.ExtractionPipeline
import app.stash.pipeline.FilingHook
import app.stash.pipeline.ReadingHook
import app.stash.pipeline.TaskHook
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.JUnitCore
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.system.exitProcess

/**
 * The rehearsal (docs/DESIGN_AUDIT_2026-12-25.md): a PC copy of the phone's database is sorted the way card 50 would sort it
 * on the phone ("Sort N notes", then "Sort the rest"), with the app's own classes. `:app:rehearseFiler` runs it.
 *
 * The notes are REAL. Everything with a word of one goes into the `out` folder, which must be outside the repository; the
 * console gets counts and money only. Only `-Psend=yes` opens a connection: it SENDS the eligible notes and COSTS money.
 *
 * Not the phone's: the settings file (the close setting and task lifetimes are the defaults; the outing card and the
 * reminder alarms are left out), and the switch is taken to come on at the moment of the run.
 */
object Rehearsal {
    /** A reason not to run. Its message holds no note words, so it may be printed. */
    class Refusal(message: String) : IllegalArgumentException(message)

    enum class Mode { DRY, SEND, REPLAY }

    const val ASKED = "asked"
    private const val LONGEST_WAIT_MS = 60_000L

    data class Options(
        val db: File, val out: File, val mode: Mode, val maxCents: Int? = null, val replay: File? = null,
        /** A file of questions, one a line; or [ASKED] for those the copy holds. */
        val questions: String? = null,
    ) {
        companion object {
            fun parse(args: Array<String>, repository: File = repositoryRoot()): Options {
                val m = args.associate { a -> a.substringBefore('=') to a.substringAfter('=', "") }
                val unknown = m.keys - setOf("db", "out", "send", "maxCents", "replay", "questions")
                if (unknown.isNotEmpty()) throw Refusal("unknown option $unknown")
                fun path(name: String, value: String): File {
                    val f = File(value)
                    if (value.isBlank() || !f.isAbsolute) throw Refusal("$name must be a full path")
                    return f.canonicalFile
                }
                val db = path("db", m["db"] ?: throw Refusal("db=<folder or file> is needed"))
                val out = path("out", m["out"] ?: throw Refusal("out=<folder> is needed, outside the repository"))
                if (within(out, repository.canonicalFile)) throw Refusal("out is inside the repository: it will hold real note text")
                val dbFolder = if (db.isDirectory) db else db.parentFile
                if (within(out, dbFolder) || within(dbFolder, File(out, "work"))) throw Refusal("out and db must be separate folders")
                if (!(if (db.isDirectory) File(db, "stash.db") else db).isFile) throw Refusal("there is no database at db")
                val send = m["send"]
                if (send != null && send != "yes") throw Refusal("sending needs exactly -Psend=yes")
                val replay = m["replay"]?.let { path("replay", it) }
                if (replay != null && send != null) throw Refusal("replay sends nothing: do not give it with send")
                if (replay != null && !replay.isFile) throw Refusal("there is no recording at replay")
                val cents = m["maxCents"]?.let { it.toIntOrNull()?.takeIf { c -> c > 0 } ?: throw Refusal("maxCents must be a whole number above 0") }
                if (send != null && cents == null) throw Refusal("send needs maxCents")
                if (send == null && cents != null) throw Refusal("maxCents is only for sending: give -Psend=yes, or leave it out")
                val questions = m["questions"]?.let { if (it == ASKED) it else path("questions", it).path }
                if (questions != null && questions != ASKED && !File(questions).isFile) throw Refusal("there is no file at questions")
                for (f in listOfNotNull(replay, questions?.takeIf { it != ASKED }?.let(::File))) {
                    if (within(f, File(out, "work"))) throw Refusal("out/work is emptied by a run: keep files elsewhere")
                }
                val mode = if (replay != null) Mode.REPLAY else if (send != null) Mode.SEND else Mode.DRY
                return Options(db, out, mode, cents, replay, questions)
            }

            private fun within(f: File, folder: File): Boolean {
                val p = f.canonicalFile.path.lowercase()
                val d = folder.canonicalFile.path.lowercase().trimEnd(File.separatorChar)
                return p == d || p.startsWith(d + File.separator)
            }
        }
    }

    fun repositoryRoot(): File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: throw Refusal("the repository was not found from the working folder")

    /** What the run counted: no words. */
    data class Totals(
        var databaseVersion: Int = 0, var migratedTo: Int = 0,
        var live: Int = 0, var binned: Int = 0, var noWords: Int = 0, var alreadySorted: Int = 0, var sortedOlder: Int = 0,
        var private: Int = 0, var namesPrivate: Int = 0, var pinned: Int = 0, var putBack: Int = 0, var eligible: Int = 0,
        var estimateCents: Long = 0,
        var requests: Int = 0, var requestBytes: Long = 0, var noteChars: Long = 0, var relatedSent: Int = 0,
        var sorted: Int = 0, var gaveUp: Int = 0, var waiting: Int = 0, var notRecorded: Int = 0, var matchedByWords: Int = 0,
        var things: Int = 0, var notesWithThings: Int = 0, var notesAtThingCap: Int = 0, var notesOverThingsAsked: Int = 0,
        var placeSaid: Int = 0, var placeCarried: Int = 0, var placeNone: Int = 0, var otherDay: Int = 0,
        var toDos: Int = 0, var toDosOpen: Int = 0, var toDosStopped: Int = 0, var toDosRemind: Int = 0,
        var noDay: Int = 0, var titleCutShort: Int = 0, var itemsAtThingsAsked: Int = 0, var boughtNoShop: Int = 0,
        var tokensIn: Long = 0, var tokensOut: Long = 0, var costNanos: Long = 0, var stoppedAtCap: Boolean = false,
        var keyRefused: Boolean = false, var storedQuestions: Int = 0,
        var questions: Int = 0, var bySentence: Int = 0, var byList: Int = 0, var closestOnly: Int = 0, var notAnswered: Int = 0,
        val failures: MutableMap<String, Int> = sortedMapOf(),
    )

    /** One request and what came of it. The key is a header, and no header is kept. */
    private class Exchange(val request: String, val status: Int?, val reply: String)

    private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun dollars(nanos: Long) = "$" + "%.5f".format(java.util.Locale.ROOT, nanos / 1e9)

    /**
     * [transport] and [key] are asked for only in [Mode.SEND]. [say] is given counts, money and file paths, never a word of
     * a note. [pause] is what waiting for a retry does while sending.
     */
    fun run(
        o: Options,
        transport: () -> HttpPoster = { UrlConnectionPoster() },
        key: () -> String? = { System.getenv(RehearsalRun.KEY) },
        say: (String) -> Unit,
        pause: (Long) -> Unit = { Thread.sleep(it) },
    ): Totals = runBlocking {
        val apiKey = if (o.mode == Mode.SEND) key()?.takeIf { it.isNotBlank() } ?: throw Refusal("${RehearsalRun.KEY} is not set") else "none"
        val recording = o.replay?.let { JSONObject(it.readText()) }
        val t = Totals()
        val start = recording?.getLong("now") ?: System.currentTimeMillis()
        val zoneId = recording?.let { ZoneId.of(it.getString("zone")) } ?: ZoneId.systemDefault()
        val zone = { zoneId }
        val begun = System.currentTimeMillis()
        var skipped = 0L
        val clock = Clock { start + (System.currentTimeMillis() - begun) + skipped }
        val cap = if (o.mode == Mode.REPLAY) recording!!.getInt("maxCents") else o.maxCents ?: SpendGuard.LIMIT_CENTS
        o.out.mkdirs()
        val stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"))

        val file = workingCopy(o)
        val db = open(file, t)
        try {
            val repo = Repository(null, db, null, clock)
            val asked = db.openHelper.readableDatabase.query("SELECT question FROM answer_trace WHERE TRIM(question) != '' ORDER BY at").use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0).trim()) }.distinct()
            }
            t.storedQuestions = asked.size
            val questions = when (o.questions) {
                null -> emptyList()
                ASKED -> asked
                else -> File(o.questions).readLines().map { it.removePrefix("\uFEFF").trim() }.filter { it.isNotEmpty() }
            }

            // --- the transport ---
            val kept = mutableListOf<Exchange>()
            val replies = mutableMapOf<String, ArrayDeque<JSONObject>>()
            // For a request that is not as recorded (the sorting before it changed what goes with the note): by note and day.
            val byWords = mutableMapOf<Pair<String, String>, MutableList<JSONObject>>()
            val usedByWords = mutableSetOf<JSONObject>()
            fun words(said: JSONObject) = if (said.has("note")) said.getString("note") to said.optString("note_day") else null
            recording?.getJSONArray("exchanges")?.let { a ->
                for (i in 0 until a.length()) a.getJSONObject(i).let {
                    replies.getOrPut(hash(it.getString("request"))) { ArrayDeque() }.add(it)
                    words(sent(it.getString("request")))?.let { w -> byWords.getOrPut(w) { mutableListOf() }.add(it) }
                }
            }
            val recordingFile = File(o.out, "replies-$stamp.json")
            fun writeRecording() = recordingFile.writeText(
                JSONObject().put("model", AnthropicApi.MODEL).put("now", start).put("zone", zoneId.id).put("maxCents", cap)
                    .put(
                        "exchanges",
                        JSONArray().apply {
                            kept.forEach { e ->
                                put(JSONObject().put("request", e.request).apply { if (e.status == null) put("failed", e.reply) else put("status", e.status).put("body", e.reply) })
                            }
                        },
                    ).toString(1),
            )
            val inner = if (o.mode == Mode.SEND) transport() else null
            val poster = HttpPoster { r ->
                t.requests++
                t.requestBytes += r.body.toByteArray().size
                val said = sent(r.body)
                t.noteChars += said.optString("note").length
                t.relatedSent += said.optJSONArray("related")?.length() ?: 0
                val reply = when (o.mode) {
                    // Nothing is sent: a refusal that is not tried again, so the note keeps the sorting it has.
                    Mode.DRY -> HttpReply(400, "{}")
                    Mode.REPLAY -> {
                        val x = replies[hash(r.body)]?.removeFirstOrNull() ?: words(said)?.let { byWords[it] }?.let { same ->
                            t.matchedByWords++
                            (same.firstOrNull { it !in usedByWords } ?: same.first()).also { usedByWords += it }
                        }
                        if (x == null) {
                            t.notRecorded++
                            throw IOException("not recorded")
                        }
                        if (x.has("failed")) throw IOException("recorded failure")
                        HttpReply(x.getInt("status"), x.getString("body"))
                    }
                    Mode.SEND -> try {
                        inner!!.post(r).also {
                            kept += Exchange(r.body, it.status, it.body)
                            writeRecording() // after each, so that a reply paid for is never lost
                        }
                    } catch (e: IOException) {
                        kept += Exchange(r.body, null, e.javaClass.simpleName)
                        writeRecording()
                        throw e
                    }
                }
                if (o.mode != Mode.DRY && (reply.status == 401 || reply.status == 403)) t.keyRefused = true
                reply
            }

            // --- the app's own classes, put together as Container does ---
            val spend = SpendGuard(MemorySpendStore(), AnthropicApi.PRICES, clock::now, zone, cap)
            var used = ModelUsage.NONE
            val filer = AnthropicFiler(GatedPoster(OutboundGate { }, poster), { apiKey }, { spend.add(it); used += it })
            val store = { Store.Ready(db) }
            val rules = RulesExtractor()
            val queue = MemoryCaptureIdList()
            var from: Long? = null
            val leftOut = MemoryCaptureIdList() // the phone's "put back" list, empty there
            val earlier = EarlierNotes(db, repo.captures, queue, MemoryCaptureIdList(), leftOut, AnthropicApi.PRICES, { from }, clock::now, zone)
            val hooks = {
                listOf(
                    TaskHook(store, { CloseSetting.parse(null) }, clock, zone = zone),
                    FilingHook(store, clock, zone = zone), ReadingHook(store, clock),
                )
            }
            fun pipeline(hosted: Boolean) = ExtractionPipeline(
                store = store, rules = rules, hostedExtractor = { filer.takeIf { hosted } }, hostedOn = { hosted }, hasKey = { hosted },
                networkAvailable = { true }, clock = clock, zone = zone, canSpend = { !spend.atLimit() }, sendFrom = { from },
                earlier = earlier, hooks = hooks,
            )

            // What still waits is read by the phone's rules before he can tap anything. Nothing is sent: no model here.
            val before = pipeline(hosted = false)
            do { val pass = before.runPass() } while (pass.moreWaiting)
            from = clock.now() // the switch comes on

            val live = db.captures().live().map { it.capture }.sortedBy { it.createdAt }
            val unsorted = earlier.unsorted()
            val eligible = unsorted.notes.map { it.id }.toSet()
            t.live = live.size
            t.binned = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM capture WHERE deleted_at IS NOT NULL").use { it.moveToFirst(); it.getInt(0) }
            t.noWords = live.count { it.text.isBlank() }
            val byModel = live.filter { it.text.isNotBlank() && FilerScript.isFiler(repo.captures.currentExtraction(it.id)?.extractor) }.map { it.id }.toSet()
            t.alreadySorted = byModel.size
            t.sortedOlder = earlier.sortedUnderAnOlderInstruction().notes.size
            t.private = live.count { it.text.isNotBlank() && it.id !in byModel && it.sensitive }
            t.namesPrivate = unsorted.private - t.private
            t.pinned = unsorted.pinned
            t.putBack = unsorted.putBack
            t.eligible = eligible.size
            t.estimateCents = EarlierRules.estimateCents(earlier.meanNoteNanos(), eligible.size)
            val had = eligible.associateWith { describe(db, it) }

            // --- "Sort N notes", then "Sort the rest" ---
            val sorting = EarlierSorting(
                db, repo.captures, repo.records, earlier, MemoryEarlierRunStore(), rules, hooks = hooks, spend = spend,
                allowed = { true }, online = { true }, askForPass = {}, clock = clock,
            )
            val phone = pipeline(hosted = true)
            suspend fun drain() {
                while (queue.all().isNotEmpty()) {
                    val made = t.requests
                    val pass = phone.runPass()
                    if (spend.atLimit() || t.keyRefused) return
                    if (pass.moreWaiting) continue
                    val wait = pass.nextDelayMs ?: return
                    // A longer back-off than a minute, or a pass that tried nothing: left waiting.
                    if (wait > LONGEST_WAIT_MS || t.requests == made) return
                    if (o.mode == Mode.SEND) pause(wait)
                    skipped += wait + 1
                }
            }
            sorting.sortFirst()
            drain()
            // Nothing is sorted in a dry run, so the first batch would be offered again as "the rest" and counted twice.
            if (o.mode == Mode.DRY) eligible.filter { id -> db.extractions().forCapture(id).any { it.status == ExtractionStatus.FAILED && it.at >= start } }.forEach(leftOut::add)
            if (!spend.atLimit() && !t.keyRefused) {
                sorting.sortRest()
                drain()
            }
            t.stoppedAtCap = spend.atLimit()
            t.tokensIn = used.prompt
            t.tokensOut = used.output
            t.costNanos = spend.spentNanos()

            // --- the report ---
            val notes = StringBuilder()
            for (c in live.filter { it.id in eligible }) {
                if (o.mode == Mode.DRY) {
                    notes.appendLine("\n${day(c, zoneId)}  ${c.text}").appendLine("  phone:").appendLine(had.getValue(c.id))
                    continue
                }
                val runs = db.extractions().forCapture(c.id)
                val filed = FilerScript.isFiler(repo.captures.currentExtraction(c.id)?.extractor)
                notes.appendLine("\n${day(c, zoneId)}  ${c.text}").appendLine("  phone:").appendLine(had.getValue(c.id))
                if (filed) {
                    t.sorted++
                    count(db, c, zoneId, t)
                    notes.appendLine("  model:").appendLine(describe(db, c.id))
                } else {
                    val why = runs.lastOrNull { it.status == ExtractionStatus.FAILED && it.error != null && it.at >= start }?.error
                    val state = db.captures().get(c.id)?.extractState
                    if (why != null) t.failures.merge(why, 1, Int::plus)
                    // Not sorted and no longer waiting: the model gave nothing to use, and the phone's sorting stays.
                    // One that was never tried (the cap, or a refused key, came first) is waiting too.
                    val still = why == null || c.id in queue.all() || state == ExtractState.RETRY || state == ExtractState.PENDING
                    if (still) t.waiting++ else t.gaveUp++
                    notes.appendLine("  model: not sorted (${if (still) "still waiting" else "given up"}${why?.let { ", $it" }.orEmpty()})")
                }
            }

            // --- the questions, as the phone answers them with no hosted call ---
            val answers = StringBuilder()
            val engine = AskEngine(Lookups(repo.ask, clock::now, zone), repo.traces, clock::now, zone, "rehearsal")
            for (q in questions) {
                val r = engine.ask(q)
                t.questions++
                when (r.kind) {
                    AskResult.Kind.ANSWER, AskResult.Kind.QUOTE -> t.bySentence++
                    AskResult.Kind.LIST -> {
                        t.byList++
                        if (r.text == AnswerWriter.LIST_CLOSEST) t.closestOnly++
                    }
                    AskResult.Kind.NOTHING -> t.notAnswered++
                }
                answers.appendLine("\nQ: $q").appendLine("  [${r.kind.name.lowercase()}] ${r.text}")
                r.extras.forEach { answers.appendLine("  ${it.text}") }
                r.sources.forEach { answers.appendLine("    - ${it.age}: ${it.quote}") }
            }

            val summary = summary(o, t)
            val report = File(o.out, "report-$stamp.txt")
            report.writeText(
                summary.joinToString("\n") + "\n\n=== NOTES ===\n$notes" +
                    if (questions.isEmpty()) "" else "\n=== QUESTIONS (${if (o.mode == Mode.DRY) "asked of the phone's own sorting" else "asked of the filed copy"}) ===\n$answers",
            )
            summary.forEach(say)
            say("report: ${report.path}")
            if (o.mode == Mode.SEND && kept.isNotEmpty()) say("replies recorded in ${recordingFile.path}")
            say("the out folder holds real note text: delete it when done")
            t
        } finally {
            db.close()
        }
    }

    private fun summary(o: Options, t: Totals): List<String> = buildList {
        add("mode: ${o.mode.name.lowercase()}" + if (o.mode == Mode.SEND) " (notes were SENT)" else " (nothing was sent)")
        add("database version ${t.databaseVersion}; " + if (t.databaseVersion == t.migratedTo) "no migration" else "working copy migrated to ${t.migratedTo}")
        add("notes: ${t.live} live; ${t.binned} binned")
        add("eligible: ${t.eligible}")
        add(
            "left out: ${t.private} Private; ${t.namesPrivate} naming a Private subject; ${t.pinned} pinned; ${t.noWords} with no words; " +
                "${t.alreadySorted} already sorted by the model (${t.sortedOlder} under an older instruction); ${t.putBack} put back",
        )
        add("estimated cost (the app's own estimate): ${t.estimateCents} cents")
        val how = when (o.mode) {
            Mode.DRY -> "would be sent (earlier items follow the phone's sorting, so about)"
            Mode.SEND -> "sent"
            Mode.REPLAY -> "replayed"
        }
        add("$how: ${t.requests} requests, ${t.requestBytes} bytes in all, of which note words ${t.noteChars} characters; ${t.relatedSent} earlier items with them")
        if (o.mode == Mode.REPLAY) add("replies matched by the note's words only (the request differed): ${t.matchedByWords}")
        if (o.mode != Mode.DRY) {
            add("sorted: ${t.sorted}; given up: ${t.gaveUp}; still waiting: ${t.waiting}" + if (o.mode == Mode.REPLAY) "; requests with no recorded reply: ${t.notRecorded}" else "")
            if (t.failures.isNotEmpty()) add("failures: ${t.failures}")
            add("things kept: ${t.things} in ${t.notesWithThings} notes; notes at the cap of ${FilerShape.KEEP_THINGS} for one item: ${t.notesAtThingCap}; notes with an item over ${FilerShape.MAX_THINGS}: ${t.notesOverThingsAsked}")
            add("places: ${t.placeSaid} said; ${t.placeCarried} carried; ${t.placeNone} none")
            add("notes with a day other than the day made: ${t.otherDay}")
            add("items with no day: ${t.noDay}")
            add("items whose title is the note cut short: ${t.titleCutShort}")
            add("items with exactly ${FilerShape.MAX_THINGS} things: ${t.itemsAtThingsAsked}")
            add("purchase items with no shop: ${t.boughtNoShop}")
            add("to-dos found: ${t.toDos}; open: ${t.toDosOpen}; stopped at once: ${t.toDosStopped}; would now remind: ${t.toDosRemind}")
            add("tokens: ${t.tokensIn} in, ${t.tokensOut} out; cost ${dollars(t.costNanos)}" + if (o.mode == Mode.REPLAY) " (paid when recorded)" else "")
            if (t.stoppedAtCap) add("STOPPED at the cap")
            if (t.keyRefused) add("STOPPED: the key was refused")
        }
        add("questions stored in the copy: ${t.storedQuestions}")
        if (o.questions != null) {
            add("questions asked: ${t.questions}; by a sentence: ${t.bySentence}; by a list: ${t.byList} (closest notes only: ${t.closestOnly}); not answered: ${t.notAnswered}")
        }
    }

    /** The request's own JSON of the note, as sent. */
    private fun sent(body: String): JSONObject = runCatching {
        JSONObject(JSONObject(body).getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
    }.getOrDefault(JSONObject())

    private fun day(c: CaptureEntity, fallback: ZoneId): LocalDate =
        Instant.ofEpochMilli(c.createdAt).atZone(c.zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: fallback).toLocalDate()

    private suspend fun records(db: StashDatabase, captureId: String): List<RecordEntity> =
        db.records().forCapture(captureId).filter { it.deletedAt == null }.sortedBy { it.seq }

    private suspend fun place(db: StashDatabase, r: RecordEntity): String? {
        val task = db.tasks().get(r.id)
        return (r.placeSubjectId ?: task?.atPlaceSubjectId)?.let { db.subjects().nameOf(it) } ?: r.placeText ?: task?.atPlaceText
    }

    private suspend fun describe(db: StashDatabase, captureId: String): String = records(db, captureId).map { r ->
        val things = db.recordThings().forRecord(r.id).mapNotNull { db.subjects().nameOf(it.subjectId) }
        val task = db.tasks().get(r.id)
        "    ${r.kind.name.lowercase()} | ${r.title} | things ${things.joinToString().ifEmpty { "-" }} | " +
            "place ${place(db, r) ?: "-"}${r.placeFrom?.let { " (${it.name.lowercase()})" }.orEmpty()} | day ${r.day?.let { LocalDate.ofEpochDay(it) } ?: "-"}" +
            (if (r.saidNow == true) " | now" else "") +
            task?.let { " | ${it.state.name.lowercase()}${if (it.quiet) ", quiet" else ""}${it.nextNudgeOn?.let { on -> ", reminds $on" }.orEmpty()}" }.orEmpty()
    }.joinToString("\n").ifEmpty { "    (nothing)" }

    private suspend fun count(db: StashDatabase, c: CaptureEntity, zone: ZoneId, t: Totals) {
        val mine = records(db, c.id)
        val things = mine.map { db.recordThings().forRecord(it.id).size }
        t.things += things.sum()
        if (things.sum() > 0) t.notesWithThings++
        if (things.any { it >= FilerShape.KEEP_THINGS }) t.notesAtThingCap++
        if (things.any { it > FilerShape.MAX_THINGS }) t.notesOverThingsAsked++
        val places = mine.filter { place(db, it) != null }
        val carried = setOf(PlaceFrom.EARLIER_NOTE, PlaceFrom.NEARBY)
        when {
            places.any { it.placeFrom !in carried } -> t.placeSaid++
            places.isNotEmpty() -> t.placeCarried++
            else -> t.placeNone++
        }
        val made = day(c, zone).toEpochDay()
        if (mine.any { it.day != null && it.day != made }) t.otherDay++
        t.noDay += mine.count { it.kind != RecordKind.TASK && it.day == null }
        t.titleCutShort += mine.count { it.title.length < it.quote.length && it.quote.startsWith(it.title) }
        t.itemsAtThingsAsked += things.count { it == FilerShape.MAX_THINGS }
        t.boughtNoShop += mine.count { it.kind == RecordKind.EVENT && it.act == Act.BOUGHT && place(db, it) == null }
        for (r in mine.filter { it.kind == RecordKind.TASK }) {
            val task = db.tasks().get(r.id) ?: continue
            t.toDos++
            if (task.state == TaskState.OPEN) t.toDosOpen++
            if (task.state == TaskState.EXPIRED) t.toDosStopped++
            if (task.state == TaskState.OPEN && !task.quiet && task.nextNudgeOn != null) t.toDosRemind++
        }
    }

    /** A copy under `out/work`, made afresh. The given files are only read. */
    private fun workingCopy(o: Options): File {
        val source = if (o.db.isDirectory) File(o.db, "stash.db") else o.db
        val work = File(o.out, "work")
        work.deleteRecursively()
        check(work.mkdirs()) { "the working folder could not be made" }
        val target = File(work, "stash.db")
        source.copyTo(target)
        // Not the -shm: SQLite makes it again from the other two.
        File(source.path + "-wal").takeIf { it.isFile }?.copyTo(File(target.path + "-wal"))
        return target
    }

    /** Opened as the app opens it, at a path of our own, with the app's migrations. */
    private fun open(file: File, t: Totals): StashDatabase {
        t.databaseVersion = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.version }
        val app: Context = RuntimeEnvironment.getApplication()
        val db = Room.databaseBuilder(At(app, file), StashDatabase::class.java, file.name)
            .addMigrations(*Migrations.ALL).allowMainThreadQueries().build()
        t.migratedTo = db.openHelper.writableDatabase.version
        return db
    }

    /** A context in which the database of [file]'s name is [file]. */
    private class At(base: Context, private val file: File) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getDatabasePath(name: String): File = if (name == file.name) file else super.getDatabasePath(name)
    }
}

/**
 * The run itself, inside Robolectric because it works on a real database. Excluded from every test task
 * (build.gradle.kts), and it does nothing unless [main] started it.
 */
@RunWith(RobolectricTestRunner::class)
class RehearsalRun {
    @Test fun run() {
        assumeTrue(System.getProperty(STARTED) == "yes")
        val args = System.getProperty("$STARTED.args").orEmpty().split('\n').filter { it.isNotEmpty() }.toTypedArray()
        var out: File? = null
        try {
            val o = Rehearsal.Options.parse(args)
            out = o.out
            Rehearsal.run(o, say = ::println)
        } catch (e: Rehearsal.Refusal) {
            println("refused: ${e.message}")
            throw e
        } catch (e: Throwable) {
            // A message may hold words of a note: the trace goes to the out folder, the console gets the class.
            out?.let { File(it, "error.txt").apply { parentFile.mkdirs() }.writeText(e.stackTraceToString()) }
            println("failed: ${e.javaClass.simpleName}" + if (out != null) "; the trace is in error.txt in the out folder" else "")
            throw e
        }
    }

    companion object {
        const val STARTED = "stash.rehearseFiler"
        const val KEY = "STASH_ANTHROPIC_KEY"
    }
}

fun main(args: Array<String>) {
    System.setProperty(RehearsalRun.STARTED, "yes")
    System.setProperty("${RehearsalRun.STARTED}.args", args.joinToString("\n"))
    val r = JUnitCore.runClasses(RehearsalRun::class.java)
    // Said already by the run; anything from outside it is named by class only.
    r.failures.forEach { System.err.println("failed: ${it.exception.javaClass.simpleName}") }
    exitProcess(if (r.wasSuccessful()) 0 else 1)
}
