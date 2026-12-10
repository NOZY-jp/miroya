package jp.nozy.miroya.ui.action

import jp.nozy.miroya.alarm.AlarmScheduler
import jp.nozy.miroya.alarm.AlarmScheduleCoordinator
import jp.nozy.miroya.alarm.FakeAlarmClockGateway
import jp.nozy.miroya.alarm.FiringStop
import jp.nozy.miroya.alarm.ScheduleResult
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.domain.InMemoryAlarmStorage
import jp.nozy.miroya.ui.model.AlarmEditDraft
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * S2 の保存・削除（仕様 §1・§4、AC6 / AC7 / AC12 / AC16 / AC17）。
 */
class AlarmEditActionsTest {

    private val zone = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-10T00:00:00Z")

    private lateinit var repository: AlarmRepository
    private lateinit var gateway: FakeAlarmClockGateway
    private lateinit var actions: AlarmEditActions

    @Before
    fun setUp() {
        repository = AlarmRepository.create(InMemoryAlarmStorage())
        gateway = FakeAlarmClockGateway()
        val coordinator = AlarmScheduleCoordinator(
            repository = repository,
            scheduler = AlarmScheduler(gateway),
            firingStop = FiringStop.None,
        )
        actions = AlarmEditActions(repository, coordinator)
    }

    private fun alarm(id: String, triggerAt: Instant) = Alarm(
        id = "alarm-$id",
        occurrenceId = "occ-$id",
        triggerAt = triggerAt,
        timeZone = zone,
        label = "旧ラベル",
    )

    @Test
    fun createsANewAlarmAndSchedulesIt() = runBlocking {
        val draft = AlarmEditDraft.new(now, zone).withTime(6, 30).withLabel("起床")

        val result = actions.save(before = null, draft = draft, now = now, zone = zone)

        result as SaveResult.Saved
        assertTrue(result.schedule is ScheduleResult.Scheduled)
        val saved = repository.listActive().single()
        assertEquals("起床", saved.label)
        assertEquals(Instant.parse("2026-12-10T21:30:00Z"), saved.triggerAt)
        assertEquals(saved.triggerAt, gateway.scheduled[saved.occurrenceId]?.triggerAt)
    }

    @Test
    fun keepsTheOccurrenceWhenOnlyTheLabelChanges() = runBlocking {
        // AC17: ラベル編集では id と occurrence_id を維持し updated_at を更新する。
        val before = alarm("a", Instant.parse("2026-12-11T03:00:00Z"))
        repository.save(before, now)

        val result = actions.save(
            before = before,
            draft = AlarmEditDraft.from(before, zone).withLabel("薬"),
            now = now,
            zone = zone,
        )

        result as SaveResult.Saved
        assertEquals("occ-a", result.alarm.occurrenceId)
        assertEquals(before.triggerAt, result.alarm.triggerAt)
        val saved = repository.get("alarm-a")!!
        assertEquals("薬", saved.label)
        assertEquals(before.occurrenceId, saved.occurrenceId)
        assertEquals(before.triggerAt, saved.triggerAt)
        assertEquals(now, saved.updatedAt)
    }

    @Test
    fun keepsTheOccurrenceWhenOnlyVibrationChanges() = runBlocking {
        // AC12 / AC17: 振動スイッチだけの変更でも予約は作り直さない。
        val before = alarm("a", Instant.parse("2026-12-11T03:00:00Z"))
        repository.save(before, now)

        val result = actions.save(
            before = before,
            draft = AlarmEditDraft.from(before, zone)
                .withVibrateNotification(false)
                .withVibrateOverlay(true),
            now = now,
            zone = zone,
        )

        result as SaveResult.Saved
        assertEquals("occ-a", result.alarm.occurrenceId)
        assertFalse(result.alarm.vibrateNotification)
        assertTrue(result.alarm.vibrateOverlay)
    }

    @Test
    fun issuesANewOccurrenceWhenTheTimeChanges() = runBlocking {
        // AC17: 発火日時の変更で occurrence_id が変わり、前の予約は取り消される。
        val before = alarm("a", Instant.parse("2026-12-11T03:00:00Z"))
        repository.save(before, now)
        AlarmScheduler(gateway).schedule(before, now)

        val result = actions.save(
            before = before,
            draft = AlarmEditDraft.from(before, zone).withTime(7, 15),
            now = now,
            zone = zone,
        )

        result as SaveResult.Saved
        assertTrue(result.alarm.occurrenceId != before.occurrenceId)
        assertEquals(listOf("occ-a"), gateway.cancelled.map { it.occurrenceId })
        assertEquals(result.alarm.occurrenceId, gateway.scheduled.keys.single())
        assertEquals(result.alarm.occurrenceId, repository.get("alarm-a")!!.occurrenceId)
    }

    @Test
    fun savesEvenWhenExactAlarmsAreNotAllowed() = runBlocking {
        // AC6: 未許可でも保存はでき、「予約できていません」として扱える。
        gateway.exactAlarmAllowed = false
        val draft = AlarmEditDraft.new(now, zone).withTime(6, 30)

        val result = actions.save(before = null, draft = draft, now = now, zone = zone)

        result as SaveResult.Saved
        assertTrue(result.schedule is ScheduleResult.ExactAlarmNotAllowed)
        assertNotNull(repository.listActive().single())
    }

    @Test
    fun refusesANonexistentTimeWithoutSaving() = runBlocking {
        val nyZone = ZoneId.of("America/New_York")
        val nyNow = Instant.parse("2026-03-07T12:00:00Z")

        val result = actions.save(
            before = null,
            draft = AlarmEditDraft.new(nyNow, nyZone).withTime(2, 30),
            now = nyNow,
            zone = nyZone,
        )

        assertTrue(result is SaveResult.NonexistentTime)
        assertTrue(repository.listActive().isEmpty())
    }

    @Test
    fun deletesWithAConfirmationFlagAndCancelsTheSchedule() = runBlocking {
        // AC16: 論理削除で一覧から消え、予約も取り消す。
        val before = alarm("a", Instant.parse("2026-12-11T03:00:00Z"))
        repository.save(before, now)
        AlarmScheduler(gateway).schedule(before, now)

        actions.delete(before, now)

        assertTrue(repository.listActive().isEmpty())
        assertNotNull(repository.get("alarm-a")!!.deletedAt)
        assertTrue(gateway.scheduled.isEmpty())
    }

    @Test
    fun loadsAnAlarmForEditing() = runBlocking {
        val before = alarm("a", Instant.parse("2026-12-11T03:00:00Z"))
        repository.save(before, now)

        assertEquals("alarm-a", actions.load("alarm-a")?.id)
        assertNull(actions.load("missing"))
    }

    @Test
    fun previewsTheScheduleThatWillBeSaved() {
        val draft = AlarmEditDraft.new(now, zone).withTime(6, 30)

        val preview = actions.preview(now = now, zone = zone, draft = draft)

        assertTrue(preview is jp.nozy.miroya.ui.model.EditPreview.Ready)
        assertEquals(
            Instant.parse("2026-12-10T21:30:00Z"),
            (preview as jp.nozy.miroya.ui.model.EditPreview.Ready).triggerAt,
        )
    }

    @Test
    fun rescuesAStoppedAlarmThroughAReschedule() = runBlocking {
        // AC10 / AC17: 停止済みは明示的な再予約で新しい occurrence_id を作る。
        val before = alarm("a", Instant.parse("2026-12-09T03:00:00Z")).copy(state = AlarmState.STOPPED)
        repository.save(before, now)

        val result = actions.save(
            before = before,
            draft = AlarmEditDraft.from(before, zone).withTime(9, 0),
            now = now,
            zone = zone,
        )

        result as SaveResult.Saved
        assertTrue(result.alarm.occurrenceId != before.occurrenceId)
        assertEquals(AlarmState.PENDING, repository.get("alarm-a")!!.state)
        assertTrue(result.alarm.enabled)
    }
}
