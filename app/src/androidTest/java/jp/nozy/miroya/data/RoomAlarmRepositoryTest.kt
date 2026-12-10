package jp.nozy.miroya.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmRules
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.domain.FireOutcome
import jp.nozy.miroya.domain.StopOutcome
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId

/**
 * Room / SQLite の実装が仕様 §4.1 の 11 列と発火状態を永続化し、リポジトリの契約を満たすことを実機相当で確認する。
 */
@RunWith(AndroidJUnit4::class)
class RoomAlarmRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-10T00:00:00Z")
    private val triggerAt = Instant.parse("2026-12-10T03:00:00Z")

    private lateinit var database: MiroyaDatabase
    private lateinit var repository: AlarmRepository

    @Before
    fun setUp() {
        context.deleteDatabase(TEST_DB)
        database = openDatabase()
        repository = AlarmRepository.create(RoomAlarmStorage(database.alarmDao()))
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(TEST_DB)
    }

    private fun openDatabase(): MiroyaDatabase =
        Room.databaseBuilder(context, MiroyaDatabase::class.java, TEST_DB).build()

    private fun alarm(
        id: String = "alarm-1",
        occurrenceId: String = "occ-1",
        triggerAt: Instant = Instant.parse("2026-12-10T03:00:00Z"),
        state: AlarmState = AlarmState.PENDING,
        enabled: Boolean = true,
        deletedAt: Instant? = null,
    ) = Alarm(
        id = id,
        occurrenceId = occurrenceId,
        triggerAt = triggerAt,
        timeZone = tokyo,
        label = "くすり",
        enabled = enabled,
        vibrateNotification = false,
        vibrateOverlay = true,
        updatedAt = now,
        deletedAt = deletedAt,
        state = state,
    )

    @Test
    fun allElevenColumnsRoundTrip() = runBlocking {
        val saved = alarm()
        repository.save(saved, now)

        val loaded = repository.get("alarm-1")
        assertNotNull(loaded)
        assertEquals(saved.id, loaded!!.id)
        assertEquals(saved.occurrenceId, loaded.occurrenceId)
        assertEquals(saved.triggerAt, loaded.triggerAt)
        assertEquals(tokyo, loaded.timeZone)
        assertEquals("くすり", loaded.label)
        assertTrue(loaded.enabled)
        assertEquals(false, loaded.vibrateNotification)
        assertEquals(true, loaded.vibrateOverlay)
        assertEquals(now, loaded.updatedAt)
        assertNull(loaded.deletedAt)
        assertEquals("local", loaded.origin)
        assertEquals(AlarmState.PENDING, loaded.state)
    }

    @Test
    fun columnsAreStoredWithSpecNamesAndTypes() = runBlocking {
        // 11 列の名前・型（TEXT / INTEGER）が仕様どおり SQLite に入っていることを直接確認する。
        repository.save(alarm(), now)

        database.openHelper.readableDatabase.query("PRAGMA table_info(alarms)").use { cursor ->
            val types = buildMap {
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                val typeIndex = cursor.getColumnIndexOrThrow("type")
                while (cursor.moveToNext()) {
                    put(cursor.getString(nameIndex), cursor.getString(typeIndex))
                }
            }
            assertEquals(
                mapOf(
                    "id" to "TEXT",
                    "occurrence_id" to "TEXT",
                    "trigger_at" to "INTEGER",
                    "time_zone" to "TEXT",
                    "label" to "TEXT",
                    "enabled" to "INTEGER",
                    "vibrate_notification" to "INTEGER",
                    "vibrate_overlay" to "INTEGER",
                    "updated_at" to "INTEGER",
                    "deleted_at" to "INTEGER",
                    "origin" to "TEXT",
                ),
                types,
            )
        }
    }

    @Test
    fun fireOnceThenDuplicateStopIsIdempotent() = runBlocking {
        repository.save(alarm(), now)

        assertEquals(FireOutcome.FIRED, repository.fire("occ-1", triggerAt, now))
        assertEquals(FireOutcome.ALREADY_FIRING, repository.fire("occ-1", triggerAt, now))
        assertEquals(AlarmState.FIRING, repository.get("alarm-1")!!.state)

        assertEquals(StopOutcome.STOPPED, repository.stop("occ-1", now))
        assertEquals(StopOutcome.ALREADY_STOPPED, repository.stop("occ-1", now))
        assertEquals(AlarmState.STOPPED, repository.get("alarm-1")!!.state)
        assertEquals(FireOutcome.STALE, repository.fire("occ-1", triggerAt, now))
    }

    @Test
    fun fireStateSurvivesReopen() = runBlocking {
        repository.save(alarm(), now)
        repository.fire("occ-1", triggerAt, now)

        val reopened = openDatabase()
        try {
            val reloaded = AlarmRepository.create(RoomAlarmStorage(reopened.alarmDao()))
            assertEquals(AlarmState.FIRING, reloaded.get("alarm-1")!!.state)
            assertEquals(FireOutcome.ALREADY_FIRING, reloaded.fire("occ-1", triggerAt, now))
        } finally {
            reopened.close()
        }
    }

    @Test
    fun rescheduleInvalidatesOldOccurrence() = runBlocking {
        val saved = alarm()
        repository.save(saved, now)

        val rescheduled = AlarmRules.rescheduled(
            alarm = repository.get("alarm-1")!!,
            triggerAt = Instant.parse("2026-12-11T03:00:00Z"),
            timeZone = tokyo,
            now = now,
            newOccurrenceId = { "occ-2" },
        )
        repository.save(rescheduled, now)

        assertEquals(FireOutcome.STALE, repository.fire("occ-1", triggerAt, now))
        assertEquals(FireOutcome.FIRED, repository.fire("occ-2", triggerAt.plusSeconds(86400), now))

        val oldOccurrence = repository.occurrence("occ-1")
        assertNotNull(oldOccurrence)
        assertEquals("alarm-1", oldOccurrence!!.alarmId)
        assertEquals(AlarmState.PENDING, oldOccurrence.state)
    }

    @Test
    fun labelOnlyEditKeepsOccurrenceId() = runBlocking {
        val saved = alarm()
        repository.save(saved, now)

        val edited = AlarmRules.withDetails(
            alarm = repository.get("alarm-1")!!,
            label = "あたらしい",
            vibrateNotification = true,
            vibrateOverlay = true,
            now = now.plusSeconds(30),
        )
        repository.save(edited, now.plusSeconds(30))

        val loaded = repository.get("alarm-1")!!
        assertEquals("occ-1", loaded.occurrenceId)
        assertEquals(saved.triggerAt, loaded.triggerAt)
        assertEquals("あたらしい", loaded.label)
        assertEquals(now.plusSeconds(30), loaded.updatedAt)
    }

    @Test
    fun logicalDeleteHidesFromListAndSurvivesReopen() = runBlocking {
        // AC16: 一覧から消え、再起動（DB を開き直し）しても復活しない。行は残る。
        repository.save(alarm(id = "alarm-1", occurrenceId = "occ-1"), now)
        repository.save(
            alarm(id = "alarm-2", occurrenceId = "occ-2", triggerAt = Instant.parse("2026-12-10T04:00:00Z")),
            now,
        )

        repository.logicalDelete("alarm-1", now)

        assertEquals(listOf("alarm-2"), repository.listActive().map { it.id })

        val reopened = openDatabase()
        try {
            val reloaded = AlarmRepository.create(RoomAlarmStorage(reopened.alarmDao()))
            assertEquals(listOf("alarm-2"), reloaded.listActive().map { it.id })
            assertEquals(now, reloaded.get("alarm-1")!!.deletedAt)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun listActiveOrdersByTriggerThenRegistration() = runBlocking {
        repository.save(alarm(id = "a-later", occurrenceId = "occ-a", triggerAt = Instant.parse("2026-12-10T05:00:00Z")), now)
        repository.save(alarm(id = "b-same-1", occurrenceId = "occ-b", triggerAt = Instant.parse("2026-12-10T03:00:00Z")), now)
        repository.save(alarm(id = "c-same-2", occurrenceId = "occ-c", triggerAt = Instant.parse("2026-12-10T03:00:00Z")), now.plusSeconds(1))

        assertEquals(
            listOf("b-same-1", "c-same-2", "a-later"),
            repository.listActive().map { it.id },
        )
    }

    @Test
    fun occurrenceRowsAreSeparateFromAlarmRows() = runBlocking {
        repository.save(alarm(), now)
        repository.save(alarm(id = "alarm-2", occurrenceId = "occ-2"), now)
        repository.save(
            AlarmRules.rescheduled(
                alarm = repository.get("alarm-1")!!,
                triggerAt = Instant.parse("2026-12-12T03:00:00Z"),
                timeZone = tokyo,
                now = now,
                newOccurrenceId = { "occ-3" },
            ),
            now,
        )

        val dao = database.alarmDao()
        assertEquals(2, dao.allAlarms().size)
        // 再予約で増えた行（occ-1 → occ-3）は両方残り、旧 occurrence_id の状態を判定できる。
        assertEquals(listOf("occ-1", "occ-3"), dao.occurrencesForAlarm("alarm-1").map { it.occurrenceId })
        assertEquals(listOf("occ-2"), dao.occurrencesForAlarm("alarm-2").map { it.occurrenceId })
        assertEquals("occ-3", dao.alarm("alarm-1")!!.occurrenceId)
    }

    @Test
    fun expirePreventsLateFire() = runBlocking {
        repository.save(alarm(), now)

        assertTrue(repository.expire("occ-1", now.plusSeconds(60)))
        assertEquals(AlarmState.EXPIRED, repository.get("alarm-1")!!.state)
        assertEquals(FireOutcome.STALE, repository.fire("occ-1", triggerAt, now.plusSeconds(120)))
    }

    private companion object {
        const val TEST_DB = "miroya-test.db"
    }
}
