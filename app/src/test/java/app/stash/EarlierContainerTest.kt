package app.stash

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.stash.data.CaptureEntity
import app.stash.data.Container
import app.stash.data.ExtractState
import app.stash.domain.Capability
import app.stash.domain.Outbound
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.security.SecretStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities

/** Card 50 in the app's own wiring: what the switch does to the queue, and that the queue outlives the process. */
@RunWith(RobolectricTestRunner::class)
class EarlierContainerTest {
    private val app = TestSupport.context as Application
    private var posted = 0

    private val secrets = object : SecretStore(app as Context) {
        override fun put(name: String, value: String?) = Unit
        override fun get(name: String): String = "pretend-key"
    }

    private fun make() = Container(app, HttpPoster { posted++; HttpReply(500, "{}") }, secrets)
    private val container by lazy { make() }

    private fun online() {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    }

    @Before fun setUp() {
        app.getSharedPreferences("settings", 0).edit().clear().commit()
        online()
    }

    @After fun tearDown() = container.database().close()

    private suspend fun say(text: String): CaptureEntity = container.repo.captures.insertCapture(text, text, zone = "UTC")
    private suspend fun state(c: CaptureEntity) = container.database().captures().get(c.id)!!.extractState

    private fun filing(on: Boolean) {
        Thread.sleep(2)
        container.capabilities.setSwitch(Capability.MODEL_FILING, on)
    }

    @Test fun withTheSwitchNeverTurnedOnNothingIsSentWhateverIsInTheQueue() = runBlocking {
        val c = say("The ladder is in the shed")
        container.pipeline.runPass()
        assertEquals(listOf(c.id), container.earlierNotes.queueFirst())
        container.pipeline.runPass()
        assertEquals(0, posted)
        assertNull(container.outboundCounter.stats(Outbound.EXTRACT_NOTE))
        assertEquals(ExtractState.DONE, state(c))
        assertTrue(container.earlierNotes.queued().isEmpty())
    }

    @Test fun theQueueOutlivesTheContainerAndTheSwitchTurnedOffEmptiesIt() = runBlocking {
        val notes = listOf(say("The ladder is in the shed"), say("The rake is by the gate"))
        container.pipeline.runPass()
        filing(true)
        container.earlierNotes.queueFirst()
        assertEquals(notes.map { it.id }.toSet(), make().earlierNotes.queued())
        container.pipeline.runPass()
        assertEquals(2, posted)
        assertNull("the main screen counts new notes only", container.filingWaiting())

        filing(false)
        assertTrue(container.earlierNotes.queued().isEmpty())
        filing(true) // on again before any pass: what was waiting is forgotten all the same
        container.pipeline.runPass()
        assertEquals(2, posted)
        notes.forEach { assertEquals(ExtractState.DONE, state(it)) }
    }
}
