package app.stash

import android.app.Dialog
import android.view.WindowManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.stash.backup.BackupFailure.Why
import app.stash.backup.BackupPrefs
import app.stash.backup.BackupService
import app.stash.backup.RecoveryCode
import app.stash.backup.SaveTarget
import app.stash.data.AttachmentKind
import app.stash.data.Settings
import app.stash.data.SettingsBackup
import app.stash.domain.BackupWords
import app.stash.domain.Capability
import app.stash.domain.Dbg
import app.stash.security.SecretStore
import app.stash.ui.backup.BackupController
import app.stash.ui.backup.BackupContent
import app.stash.ui.backup.BackupStep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.ZoneOffset

/** Card 10 B and C9: writing to the owner's folder, keeping old backups safe, the readable file, the settings, the screen. */
@RunWith(RobolectricTestRunner::class)
class BackupServiceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = TestSupport.context
    private val phone = Phone()
    private val folder = FakeFolder()
    private val vault = MemoryVault(RecoveryCode.newKey())
    private val prefs by lazy { BackupPrefs(ctx).also { it.folder = "here" } }
    private val work = TestSupport.tempDir()
    private val events = mutableListOf<String>()
    private var restored = 0

    private fun service(p: Phone = phone, v: MemoryVault = vault, settings: Settings? = null) = BackupService(
        { p.db }, { p.repo.attachments }, p.store, settings, v, prefs, { folder }, work, "test", { restored++ }, p.clock, { ZoneOffset.UTC },
    )

    @Before fun setUp() { Dbg.sink = app.stash.domain.EventSink { c, code, n1, n2, ref, ms -> synchronized(events) { events += "$c $code $n1 $n2 $ref $ms" } } }
    @After fun tearDown() { Dbg.sink = null; phone.close(); work.deleteRecursively() }

    private fun last() = folder.files.values.last().second

    @Test fun aBackupIsWrittenCheckedAndRestorableAndLeavesNothingBehind() = runBlocking {
        phone.fill()
        val c = service().backUpNow()
        assertEquals(3, c.notes); assertEquals(1, c.pictures); assertEquals(2, c.recordings)
        assertEquals(listOf("stash-20270115-0800.stashbak"), folder.names)
        assertFalse("no working file stays", work.exists())
        assertNull(prefs.unfinished)
        assertNotNull(prefs.lastOkAt)
        val other = Phone()
        val empty = MemoryVault()
        val s = service(other, empty)
        val code = RecoveryCode.encode(vault.key!!)
        assertFalse(s.opensWithOwnCode { last().inputStream() })
        failsWith(Why.NO_CODE) { s.check({ last().inputStream() }, null) }
        failsWith(Why.WRONG_CODE) { s.check({ last().inputStream() }, RecoveryCode.encode(RecoveryCode.newKey())) }
        s.restore({ last().inputStream() }, s.check({ last().inputStream() }, code))
        assertEquals(phone.snapshots.read(), other.snapshots.read())
        assertArrayEquals("the new phone goes on with the same code", vault.key, empty.key)
        assertEquals(1, restored)
        val log = events.joinToString("\n")
        for (group in RecoveryCode.groups(code)) assertFalse(log.contains(group))
        other.close()
    }

    @Test fun aCodeAlreadyOnThePhoneIsNotReplacedByARestore() = runBlocking {
        phone.note("k", "w"); service().backUpNow()
        val other = Phone()
        val own = RecoveryCode.newKey()
        val v = MemoryVault(own)
        val s = service(other, v)
        s.restore({ last().inputStream() }, s.check({ last().inputStream() }, RecoveryCode.encode(vault.key!!)))
        assertArrayEquals(own, v.key)
        other.close()
    }

    @Test fun theNewestFiveStayAndOnlyOurOwnAreEverDeleted() = runBlocking {
        phone.note("k", "w")
        repeat(3) { service().backUpNow() } // the same minute: the folder numbers them
        assertEquals("stash-20270115-0800 (2).stashbak", folder.names.last())
        val mine = last()
        folder.put("holiday.jpg", ByteArray(9)); folder.put("stash-20200101-0000.stashbak", ByteArray(40)); folder.put("stash-20200101-0000 copy.stashbak", mine)
        val old = vault.key
        vault.key = RecoveryCode.newKey(); service().backUpNow(); val otherCode = folder.names.last()
        vault.key = old
        repeat(6) { phone.clock.advance(3_600_000); service().backUpNow() }
        val names = folder.names
        assertTrue(names.containsAll(listOf("holiday.jpg", "stash-20200101-0000.stashbak", "stash-20200101-0000 copy.stashbak", otherCode)))
        assertEquals((10..14).map { "stash-20270115-%02d00.stashbak".format(it) }, names.filter { it.startsWith("stash-2027") && it != otherCode })
    }

    @Test fun aBackupThatFailsLeavesTheEarlierOnes() = runBlocking {
        phone.fill(); repeat(5) { service().backUpNow(); phone.clock.advance(60_000) }
        val before = folder.files.toMap()
        fun same() { assertEquals(before.keys, folder.files.keys); for ((k, v) in before) assertArrayEquals(v.second, folder.files.getValue(k).second) }

        folder.cutAfter = 5_000; failsWith(Why.WRITE_FAILED) { service().backUpNow() }; same()
        folder.cutAfter = null; folder.spoil = true; failsWith(Why.WRITE_FAILED) { service().backUpNow() }; same()
        folder.spoil = false; folder.gone = true; failsWith(Why.FOLDER_GONE) { service().backUpNow() }
        folder.gone = false; same()
        assertEquals(Why.FOLDER_GONE, prefs.lastFailure)
        // Cut off, and the leftover could not be deleted either: the next backup removes it.
        folder.cutAfter = 5_000; folder.refuseDelete = true
        failsWith(Why.WRITE_FAILED) { service().backUpNow() }
        assertEquals(6, folder.files.size)
        val leftover = folder.files.keys.last()
        folder.cutAfter = null; folder.refuseDelete = false; phone.clock.advance(60_000)
        service().backUpNow()
        assertFalse(leftover in folder.files)
        assertEquals(5, folder.files.size)
        assertNull(prefs.lastFailure)
        assertFalse(work.exists())
    }

    @Test fun anEmptyStashDoesNotPushOutGoodBackups() = runBlocking {
        failsWith(Why.NOTHING_TO_BACK_UP) { service().backUpNow() }
        assertTrue(folder.files.isEmpty())
        prefs.folder = null; failsWith(Why.NO_FOLDER) { service().backUpNow() }
        vault.key = null; failsWith(Why.NO_CODE) { service().backUpNow() }
    }

    @Test fun recordingsLeftOut() = runBlocking {
        phone.fill(); prefs.includeRecordings = false
        assertEquals(1, service().backUpNow().recordings)
        assertFalse(service().check({ last().inputStream() }, null).recordingsIncluded)
    }

    private class Target(private val fail: Boolean = false) : SaveTarget {
        val out = ByteArrayOutputStream()
        var deleted = false
        override fun openOut() = if (fail) throw java.io.IOException("no") else out
        override fun delete() { deleted = true }
    }

    @Test fun theReadableFileHoldsAllWordsAndNoFilesOrKeys() = runBlocking {
        phone.fill()
        val t = Target(); service().exportJson(t)
        val json = org.json.JSONObject(t.out.toString("UTF-8"))
        assertEquals(4, json.getJSONObject("tables").getJSONArray("capture").length())
        assertTrue(json.getJSONObject("tables").getJSONArray("capture").getJSONObject(0).getString("text").startsWith("Moved the \"blue\" kettle\n"))
        val text = t.out.toString("UTF-8")
        assertFalse(text.contains("file_key") || text.contains(RecoveryCode.encode(vault.key!!)))
        failsWith(Why.NOT_A_BACKUP) { service().check({ t.out.toByteArray().inputStream() }, null) }
        val bad = Target(fail = true); failsWith(Why.WRITE_FAILED) { service().exportJson(bad) }
        assertTrue(bad.deleted)
    }

    // ------------------------------------------------------------------ settings

    private fun raw() = ctx.getSharedPreferences("settings", 0)

    private fun Settings.changeEverything() {
        hostedEnabled = false; notificationEnabled = false; seeded = true; alwaysPrivateWords = listOf("zebra", "yak")
        pictureSize = app.stash.domain.PictureSize.LARGE; endPause = app.stash.domain.EndPause.entries.last()
        recordingQuality = app.stash.domain.RecordingQuality.entries.last(); lockedMicBlocked = true
        lockedChoice = app.stash.capture.LockedChoice.entries.last(); recordingNoticeShown = true; phoneReviewDone = true
        closeSetting = app.stash.domain.CloseSetting.entries.last(); lifetimes = app.stash.domain.TaskLifetimes(1, 2, 3, 4)
        nudge = app.stash.domain.NudgeSettings(dailyOn = false); pausedNoticePending = true
        Capability.entries.forEach { setSwitch(it, false) }
    }

    @Test fun everySettingIsOnAListAndNoKeyIsInTheBackup() {
        val s = Settings(ctx, SecretStore(ctx)); s.changeEverything()
        assertEquals("a new setting must be put on one of the lists in SettingsBackup", raw().all.keys, SettingsBackup.BACKED_UP.keys + SettingsBackup.NOT_BACKED_UP)
        assertEquals(SettingsBackup.BACKED_UP.keys, s.forBackup().keys)
        assertFalse(s.forBackup().keys.any { it.contains("key") })
        // The names come from the source too, so a setting added without being changed above is noticed.
        val source = File("src/main/java/app/stash/data/Container.kt").readText().substringAfter("class Settings(").substringBefore("class Repository(")
        val names = Regex("\"([a-z]+(?:_[a-z]+)*)\"").findAll(source).map { it.groupValues[1] }.toSet() - setOf("settings", "anthropic_key")
        assertEquals(emptySet<String>(), names - SettingsBackup.BACKED_UP.keys - SettingsBackup.NOT_BACKED_UP)
    }

    @Test fun settingsComeBackOnlyToAPhoneWithNoNotesAndNeverSwitchSendingOn() = runBlocking {
        val s = Settings(ctx, SecretStore(ctx)); s.changeEverything(); s.hostedEnabled = true
        phone.note("k", "w"); service(settings = s).backUpNow()
        val file = last()
        val all = s.forBackup()

        raw().edit().clear().commit(); s.hostedEnabled = false; s.alwaysPrivateWords = listOf("newt")
        val other = Phone()
        val there = service(other, settings = s)
        there.restore({ file.inputStream() }, there.check({ file.inputStream() }, null))
        assertFalse("a restore never switches sending on", s.hostedEnabled)
        assertEquals(listOf("newt", "zebra", "yak"), s.alwaysPrivateWords)
        assertEquals(all - "hosted_enabled" - "always_private_words", s.forBackup() - "hosted_enabled" - "always_private_words")
        assertFalse(s.lockedMicBlocked)

        // A phone that has notes keeps its own settings, but private words are added.
        s.pictureSize = app.stash.domain.PictureSize.SMALL; s.alwaysPrivateWords = emptyList()
        there.restore({ file.inputStream() }, there.check({ file.inputStream() }, null))
        assertEquals(app.stash.domain.PictureSize.SMALL, s.pictureSize)
        assertEquals(listOf("zebra", "yak"), s.alwaysPrivateWords)
        // Wrong types and unknown names do no harm.
        s.fromBackup(mapOf("life_undated" to "x", "nudge_daily_time" to Long.MAX_VALUE, "seeded" to false, "api_key" to "x", "picture_size" to "HUGE"), all = true)
        s.lifetimes; s.nudge; s.pictureSize
        assertFalse(raw().contains("api_key"))
        other.close()
    }

    // ------------------------------------------------------------------ the screen

    private fun controller(s: BackupService = service()) = BackupController(
        s, { id -> { folder.files.getValue(id).second.inputStream() } }, { Target() }, CoroutineScope(Dispatchers.Unconfined), { ZoneOffset.UTC },
    )

    private fun BackupController.settled() { val end = System.nanoTime() + 20_000_000_000; while (ui.value.step is BackupStep.Working && System.nanoTime() < end) Thread.sleep(5) }

    @Test fun setUpNeedsTheLastGroupTypedBackBeforeAnythingIsKept() {
        vault.key = null
        val c = controller(); c.refresh()
        c.newCode()
        val code = (c.ui.value.step as BackupStep.ShowCode).code
        assertFalse(c.ui.value.toString().contains(code.take(4)))
        c.codeWritten(); c.checkCode("nope")
        assertTrue((c.ui.value.step as BackupStep.CheckCode).wrong)
        assertNull(vault.key)
        c.checkCode(code.takeLast(4).lowercase())
        assertEquals(code, RecoveryCode.encode(vault.key!!))
        assertEquals(BackupWords.CODE_KEPT, c.ui.value.message)
        // Backing out of a new code, or a phone that can't store it, keeps the old one.
        val kept = vault.key
        c.newCode(); c.cancel(); assertArrayEquals(kept, vault.key)
        vault.refuses = true
        c.newCode(); val two = (c.ui.value.step as BackupStep.ShowCode).code; c.codeWritten(); c.checkCode(two.takeLast(4))
        assertArrayEquals(kept, vault.key)
        assertEquals(BackupWords.failure(Why.KEY_NOT_KEPT), c.ui.value.message)
    }

    @Test fun restoringAsksForACodeOnlyWhenItMustAndSaysWhatIsInTheFile() = runBlocking {
        phone.fill(); service().backUpNow()
        val id = folder.files.keys.last()
        val c = controller(); c.filePicked(id); c.settled()
        assertEquals(3, (c.ui.value.step as BackupStep.Confirm).contents.notes)
        c.cancel(); assertEquals(BackupStep.Home, c.ui.value.step)
        val other = Phone()
        val n = controller(service(other, MemoryVault())); n.filePicked(id); n.settled()
        n.codeEntered("abc"); n.settled()
        assertEquals(BackupWords.failure(Why.CODE_LENGTH), (n.ui.value.step as BackupStep.EnterCode).problem)
        n.codeEntered(RecoveryCode.encode(vault.key!!)); n.settled()
        assertEquals("nothing is written before the last tap", 0, other.db.captures().refs().size)
        n.restore(); n.settled()
        assertEquals("Done. 3 notes added.", n.ui.value.message)
        val bad = folder.put("x.stashbak", ByteArray(100)); n.filePicked(bad); n.settled()
        assertEquals(BackupWords.failure(Why.NOT_A_BACKUP), n.ui.value.message)
        other.close()
    }

    private fun show(c: BackupController, onSaveAs: () -> Unit = {}) = compose.setContent {
        MaterialTheme { BackupContent(c.ui.collectAsStateNow(), c, {}, {}, {}, onSaveAs) }
    }

    @androidx.compose.runtime.Composable
    private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateNow(): T {
        val s = androidx.compose.runtime.produceState(value, this) { collect { value = it } }
        return s.value
    }

    private fun secure(d: Dialog) = d.window!!.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    @Test fun theCodeIsOnlyEverInASecureWindow() {
        vault.key = null
        val c = controller(); c.refresh(); show(c)
        compose.onNodeWithTag("backup-set-up").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(secure(ShadowDialog.getLatestDialog()))
        val code = (c.ui.value.step as BackupStep.ShowCode).code
        compose.onNodeWithText(RecoveryCode.groups(code).last()).assertExists()
        compose.onNodeWithTag("backup-code-written").performScrollTo().performClick()
        compose.onNodeWithText(RecoveryCode.groups(code).last()).assertDoesNotExist()
        compose.onNodeWithTag("backup-code-done").assertIsNotEnabled()
        compose.onNodeWithTag("backup-code-field").performTextInput(code.takeLast(4))
        compose.onNodeWithTag("backup-code-done").performScrollTo().performClick()
        compose.waitForIdle()
        assertNotNull(vault.key)
        compose.onNodeWithTag("backup-now").assertExists()
    }

    @Test fun theReadableFileIsSavedOnlyAfterTheWarning() {
        var asked = 0
        val c = controller(); c.refresh(); show(c) { asked++ }
        compose.onNodeWithTag("backup-export").performScrollTo().performClick()
        assertEquals(0, asked)
        compose.onNodeWithText(BackupWords.EXPORT_WARNING).assertExists()
        compose.onNodeWithTag("backup-export-confirm").performScrollTo().performClick()
        assertEquals(1, asked)
    }

    @Test fun everyFailureHasASentence() { for (w in Why.entries) assertTrue(BackupWords.failure(w).endsWith(".")) }
}
