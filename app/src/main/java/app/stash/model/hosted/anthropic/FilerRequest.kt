package app.stash.model.hosted.anthropic

import app.stash.domain.FilerShape
import app.stash.domain.FiledType
import app.stash.domain.OutDay
import app.stash.domain.OutFields
import app.stash.domain.OutFlag
import app.stash.domain.OutList
import app.stash.domain.OutNumber
import app.stash.domain.OutTexts
import app.stash.domain.RecordKind
import app.stash.domain.SendableText
import app.stash.model.FilerScript
import app.stash.model.hosted.OutBody
import org.json.JSONObject
import java.time.format.TextStyle
import java.util.Locale

/**
 * Card 46 item 3: the one request that files a note. Everything of the owner's in it comes out of [SendableText]
 * (already blanked, never Private) and goes in as an `OutValue`, which is checked again. Shape read on Anthropic's own
 * pages on 2026-12-23: `output_config` holds `effort` and `format`; no tools and no sampling fields.
 */
object FilerRequest {
    const val MAX_TOKENS = 4_000
    /** Card 65: the room for the one asking again, after a reply was cut at [MAX_TOKENS]. */
    const val MAX_TOKENS_AGAIN = 16_000
    const val EFFORT = "medium"
    const val MAX_WORDS = 150
    const val MAX_QUOTE = 300

    fun body(text: SendableText, maxTokens: Int = MAX_TOKENS): OutBody {
        val ctx = text.context
        val out = OutTexts()
        val day = ctx.noteDay
        val fields = OutFields(
            "note_day" to day?.let(::OutDay),
            "weekday" to day?.let { out.words(it.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)) },
            "note" to out.words(text.value),
            "word_list" to OutList(ctx.words.take(MAX_WORDS).map { out.words(it) }),
            "related" to OutList(
                ctx.related.take(FilerShape.MAX_RELATED).mapIndexed { i, r ->
                    OutFields(
                        "n" to OutNumber(i + 1),
                        "type" to out.words(typeName(r.kind)),
                        "day" to OutDay(r.day),
                        "open" to OutFlag(r.open),
                        "title" to out.words(r.title),
                        "words" to out.words(r.quote, MAX_QUOTE),
                    )
                },
            ),
        )
        val json = """{"model":"${AnthropicApi.MODEL}","max_tokens":$maxTokens,"system":${JSONObject.quote(FilerScript.INSTRUCTION)},""" +
            """"messages":[{"role":"user","content":[{"type":"text","text":${JSONObject.quote(Rendered.text(fields))}}]}],""" +
            """"output_config":{"effort":"$EFFORT","format":{"type":"json_schema","schema":${FilerShape.REPLY_SCHEMA}}}}"""
        return OutBody(json, listOf(fields))
    }

    /** The reply's name for what an earlier item is. */
    private fun typeName(kind: RecordKind) = when (kind) {
        RecordKind.TASK -> FiledType.TO_DO
        RecordKind.PLACED -> FiledType.WHERE_IT_IS
        RecordKind.LOAN -> FiledType.LOAN
        RecordKind.READING -> FiledType.MEASUREMENT
        RecordKind.EVENT -> FiledType.HAPPENED
        RecordKind.REFERENCE -> FiledType.FACT
        RecordKind.IDEA -> FiledType.IDEA
        RecordKind.MUSING -> FiledType.MUSING
        RecordKind.OPINION -> FiledType.OPINION
        RecordKind.SOMEDAY -> FiledType.SOMEDAY
        RecordKind.OTHER -> FiledType.UNSURE
    }.replyName
}
