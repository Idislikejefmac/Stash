package app.stash

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.stash.capture.DirectSink
import app.stash.capture.Inbound
import app.stash.capture.InboundSink
import app.stash.data.CaptureEntity
import app.stash.data.CaptureSource
import app.stash.data.Clock
import app.stash.data.Container
import app.stash.data.ExtractState
import app.stash.data.Store
import app.stash.domain.Capability
import app.stash.domain.LeavesMyPhone
import app.stash.domain.Outbound
import app.stash.domain.OutboundRefused
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.OutBody
import app.stash.security.SecretStore
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.File
import java.time.ZoneOffset

/**
 * Card 49: the app's own wiring ([Container]), with a pretend service and a pretend key. The owner's phone has the model
 * switch on, a key saved and no stored value for the new switch: that phone must send nothing until he turns it on.
 */
@RunWith(RobolectricTestRunner::class)
class FilerOffByDefaultTest {
    private val app = TestSupport.context as Application
    private val bodies = mutableListOf<String>()
    private var status = 200

    private class PretendSecrets(context: Context) : SecretStore(context) {
        private val kept = mutableMapOf<String, String>()
        override fun put(name: String, value: String?) { if (value.isNullOrEmpty()) kept.remove(name) else kept[name] = value }
        override fun get(name: String): String? = kept[name]
    }

    private val service = HttpPoster { r ->
        bodies += r.body
        val asked = JSONObject(JSONObject(r.body).getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
        val item = JSONObject(
            """{"type":"fact","title":"Filed","topic":null,"tags":[],"people":[],"place":"","thing":"","where":"","direction":null,"when":null,
               "readings":[],"other_words":[],"link":null,"sure":"high","act":"none","things":[],"place_kinds":[],"now":false}""",
        ).put("quote", asked.getString("note"))
        val reply = JSONObject().put("items", JSONArray().put(item)).toString()
        HttpReply(
            status, JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", reply))).put("stop_reason", "end_turn")
                .put("usage", JSONObject().put("input_tokens", 10).put("output_tokens", 5)).toString(),
        )
    }

    private val secrets = PretendSecrets(app)
    private val container by lazy { Container(app, service, secrets) }

    private fun network(on: Boolean) {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val caps = ShadowNetworkCapabilities.newInstance()
        if (on) {
            shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    }

    @Before fun setUp() {
        app.getSharedPreferences("settings", 0).edit().clear().commit()
        network(true)
        container.settings.apiKey = "pretend-key"
    }

    @After fun tearDown() = container.database().close()

    private suspend fun say(text: String, private: Boolean = false): CaptureEntity {
        Thread.sleep(2) // notes and the switch are told apart by the clock
        val r = DirectSink(container.repo.captures, { emptyList() })
            .accept(Inbound.Capture.now(text, text, CaptureSource.VOICE, false, "test", Clock.System, "UTC", markPrivate = private))
        return (r as InboundSink.Result.Saved).capture
    }

    private suspend fun pass() = container.pipeline.runPass()
    private suspend fun note(c: CaptureEntity) = container.database().captures().get(c.id)!!
    private fun counted() = container.outboundCounter.stats(Outbound.EXTRACT_NOTE)?.countThisMonth ?: 0

    private fun filing(on: Boolean) {
        Thread.sleep(2)
        container.capabilities.setSwitch(Capability.MODEL_FILING, on)
    }

    private fun refused() = try {
        container.poster.post(Outbound.EXTRACT_NOTE, "https://example.invalid", emptyMap(), OutBody("{}", emptyList()))
        fail("the poster let a filing request out")
    } catch (e: OutboundRefused) {
        assertEquals(Outbound.EXTRACT_NOTE, e.kind)
    }

    @Test fun theOwnersPhoneTodaySendsNothingAndTheSwitchReadsOff() = runBlocking {
        val prefs = app.getSharedPreferences("settings", 0)
        assertFalse(prefs.contains("cap_MODEL_FILING"))
        assertTrue(container.capabilities.isOn(Capability.HOSTED_MODEL))
        assertEquals("pretend-key", container.settings.activeKey())
        assertFalse(container.capabilities.isOn(Capability.MODEL_FILING))
        assertFalse(container.capabilities.switchOn(Capability.MODEL_FILING))
        assertNull(container.settings.filingFrom)

        val c = say("The stapler is in the hall cupboard")
        pass()
        assertEquals(emptyList<String>(), bodies)
        assertEquals(0, counted())
        assertEquals(ExtractState.DONE, note(c).extractState)
        refused()
        assertNull(container.filingWaiting())
    }

    @Test fun turnedOnItSendsANewNoteOnceAndNeverAnEarlierOneOrAPrivateOne() = runBlocking {
        val before = say("The kettle is in the garage")
        pass()
        val waitingToBeRead = say("The tent is in the loft")
        val states = listOf(note(before), note(waitingToBeRead)).map { it.extractState }

        filing(true)
        assertEquals(states, listOf(note(before), note(waitingToBeRead)).map { it.extractState })
        pass()
        assertEquals("notes from before the switch are never sent", 0, bodies.size)
        assertEquals(ExtractState.DONE, note(waitingToBeRead).extractState)

        // Read again, on the owner's word or after a corrected word: still an earlier note.
        container.repo.captures.requestReread(before.id)
        pass()
        assertEquals(0, bodies.size)

        val private = say("The spare key is under the mat", private = true)
        val new = say("The stapler is in the hall cupboard")
        pass()
        assertEquals(1, bodies.size)
        assertTrue(bodies.single().contains("hall cupboard"))
        assertEquals(1, counted())
        assertEquals(ExtractState.DONE, note(private).extractState)
        assertEquals(ExtractState.DONE, note(new).extractState)
        assertEquals(1, container.sortedThisMonth())

        filing(false)
        refused()
        say("The ladder is in the shed")
        pass()
        assertEquals(1, bodies.size)
    }

    @Test fun aWaitingNoteIsSettledByTheRulesWhenTheSwitchGoesOff() = runBlocking {
        filing(true)
        network(false)
        val c = say("The stapler is in the hall cupboard")
        say("The spare key is under the mat", private = true)
        pass()
        assertEquals(ExtractState.RETRY, note(c).extractState)
        assertEquals("1 note is waiting for the model (no network).", container.filingWaiting())

        filing(false)
        assertNull(container.filingWaiting())
        pass() // still offline: the phone's rules need no network
        assertEquals(ExtractState.DONE, note(c).extractState)
        network(true)
        pass()
        assertEquals(0, bodies.size)

        // Back on: what was settled stays settled.
        filing(true)
        pass()
        assertEquals(0, bodies.size)
    }

    @Test fun withTheModelSwitchOffOrNoKeyNothingIsSent() = runBlocking {
        filing(true)
        container.capabilities.setSwitch(Capability.HOSTED_MODEL, false)
        val a = say("The stapler is in the hall cupboard")
        pass()
        container.capabilities.setSwitch(Capability.HOSTED_MODEL, true)
        container.settings.apiKey = null
        val b = say("The tent is in the loft")
        pass()
        assertEquals(0, bodies.size)
        assertEquals(ExtractState.DONE, note(a).extractState)
        assertEquals(ExtractState.DONE, note(b).extractState)
        assertNull(container.filingWaiting())
    }

    @Test fun aRefusedKeyIsSaidAndAPrivateNoteIsNeverCounted() = runBlocking {
        filing(true)
        status = 401
        say("The stapler is in the hall cupboard")
        say("The tent is in the loft")
        say("The spare key is under the mat", private = true)
        pass()
        assertEquals("2 notes are waiting for the model (the key was refused).", container.filingWaiting())
    }

    @Test fun turningEverythingOffTurnsFilingOffAndOnAgainCountsFromThen() = runBlocking {
        filing(true)
        LeavesMyPhone.turnEverythingOff { c, on -> container.capabilities.setSwitch(c, on) }
        assertFalse(container.capabilities.isOn(Capability.MODEL_FILING))
        assertNull(container.settings.filingFrom)
        val between = say("The stapler is in the hall cupboard")
        container.capabilities.setSwitch(Capability.HOSTED_MODEL, true)
        filing(true)
        assertTrue(container.settings.filingFrom!! > between.createdAt)
        val from = container.settings.filingFrom
        filing(true) // set again: the moment is not moved
        assertEquals(from, container.settings.filingFrom)
    }

    @Test fun aBackupTurnsItOnOnlyIfItWasOnAndThenCountsFromTheRestore() {
        val s = container.settings
        filing(true)
        val on = s.forBackup()
        assertEquals(true, on["cap_MODEL_FILING"])
        assertFalse(on.keys.any { it.contains("filing_from") || it.contains("key") })

        filing(false)
        val off = s.forBackup()
        s.fromBackup(off, all = true)
        assertFalse(s.isSwitchOn(Capability.MODEL_FILING))
        assertNull(s.filingFrom)
        app.getSharedPreferences("settings", 0).edit().clear().commit()
        s.fromBackup(emptyMap(), all = true) // a backup from before this switch existed
        assertFalse(s.isSwitchOn(Capability.MODEL_FILING))
        s.fromBackup(on, all = false) // a phone with notes keeps its own settings
        assertFalse(s.isSwitchOn(Capability.MODEL_FILING))

        val before = System.currentTimeMillis()
        s.fromBackup(on, all = true)
        assertTrue(s.isSwitchOn(Capability.MODEL_FILING))
        assertTrue(s.filingFrom!! >= before)
    }

    @Test fun onlyTheContainerMakesAFiler() {
        val main = File("src/main/java").walkTopDown().filter { it.extension == "kt" }
        val makers = main.filter { f -> Regex("""(?<!class )\bAnthropicFiler\s*\(|::\s*AnthropicFiler\b""").containsMatchIn(f.readText()) }.map { it.name }.toList()
        assertEquals(listOf("Container.kt"), makers)
    }
}
