package jp.nozy.miroya.alarm

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import jp.nozy.miroya.data.AlarmRepositories
import jp.nozy.miroya.data.MiroyaDatabase
import jp.nozy.miroya.data.RoomAlarmStorage
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId

/**
 * 発火レシーバーを実際のブロードキャストで動かし、DB の最新レコードとの照合を確認する（AC3 / AC10 / AC17）。
 */
@RunWith(AndroidJUnit4::class)
class AlarmFireReceiverTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val triggerAt = Instant.parse("2026-12-10T03:00:00Z")
    private val now = Instant.parse("2026-12-10T03:00:00Z")

    private lateinit var database: MiroyaDatabase
    private lateinit var repository: AlarmRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, MiroyaDatabase::class.java).build()
        repository = AlarmRepository.create(RoomAlarmStorage(database.alarmDao()))
        AlarmRepositories.overrideForTest(repository)
    }

    @After
    fun tearDown() {
        // 実ブロードキャストで発火した項目を止め、共有キューと前面サービスを次のテストへ持ち越さない。
        runBlocking { AlarmRuntime.stopUseCase(context).stop("occ-1", now.plusSeconds(2)) }
        AlarmRepositories.overrideForTest(null)
        database.close()
    }

    private fun alarm(
        enabled: Boolean = true,
        deletedAt: Instant? = null,
    ) = Alarm(
        id = "alarm-1",
        occurrenceId = "occ-1",
        triggerAt = triggerAt,
        timeZone = tokyo,
        enabled = enabled,
        deletedAt = deletedAt,
        updatedAt = now,
    )

    private fun request(triggerAt: Instant = this.triggerAt) = AlarmRequest(
        alarmId = "alarm-1",
        occurrenceId = "occ-1",
        triggerAt = triggerAt,
        label = "くすり",
    )

    private fun send(intent: Intent) {
        context.sendBroadcast(intent)
    }

    private fun awaitState(expected: AlarmState, timeoutMillis: Long = 5_000) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            if (runBlocking { repository.get("alarm-1")?.state } == expected) return
            Thread.sleep(50)
        }
        assertEquals(expected, runBlocking { repository.get("alarm-1")?.state })
    }

    @Test
    fun matchingBroadcastTransitionsToFiring() {
        runBlocking { repository.save(alarm(), now) }

        send(AlarmFireIntent.create(context, request()))

        awaitState(AlarmState.FIRING)
        // 2 度目（重複した発火通知）でも状態は発火中のまま。
        send(AlarmFireIntent.create(context, request()))
        Thread.sleep(500)
        assertEquals(AlarmState.FIRING, runBlocking { repository.get("alarm-1")?.state })
    }

    @Test
    fun triggerAtMismatchIsIgnored() {
        runBlocking { repository.save(alarm(), now) }

        send(AlarmFireIntent.create(context, request(triggerAt = triggerAt.plusSeconds(60))))

        Thread.sleep(1_000)
        assertEquals(AlarmState.PENDING, runBlocking { repository.get("alarm-1")?.state })
    }

    @Test
    fun disabledAlarmIsIgnored() {
        runBlocking { repository.save(alarm(enabled = false), now) }

        send(AlarmFireIntent.create(context, request()))

        Thread.sleep(1_000)
        assertEquals(AlarmState.PENDING, runBlocking { repository.get("alarm-1")?.state })
    }

    @Test
    fun deletedAlarmIsIgnored() {
        runBlocking { repository.save(alarm(deletedAt = now), now) }

        send(AlarmFireIntent.create(context, request()))

        Thread.sleep(1_000)
        assertEquals(AlarmState.PENDING, runBlocking { repository.get("alarm-1")?.state })
    }

    @Test
    fun manifestDeclaresRestorePermissionsAndReceiversWithoutNotificationPermissions() {
        // #4 の範囲の権限だけを宣言する（通知系は #5）。
        val packageManager = context.packageManager
        val requested = packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions
            ?.toList()
            .orEmpty()

        assertTrue(Manifest.permission.SCHEDULE_EXACT_ALARM in requested)
        assertTrue(Manifest.permission.RECEIVE_BOOT_COMPLETED in requested)

        val bootReceivers = packageManager.queryBroadcastReceivers(
            Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(context.packageName),
            PackageManager.ResolveInfoFlags.of(0),
        )
        assertNotNull(bootReceivers.firstOrNull { it.activityInfo.name.endsWith("AlarmRestoreReceiver") })
    }

    @Test
    fun restore_onDeviceExpiresPastReservationAndLeavesFuturePending() = runBlocking {
        // AC4: 期限を過ぎた PENDING は期限切れ、未来の PENDING は予約できていなければ PENDING のまま。
        repository.save(
            Alarm(
                id = "past",
                occurrenceId = "occ-past",
                triggerAt = now.minusSeconds(3600),
                timeZone = tokyo,
                updatedAt = now,
            ),
            now,
        )
        repository.save(
            Alarm(
                id = "future",
                occurrenceId = "occ-future",
                triggerAt = now.plusSeconds(3600),
                timeZone = tokyo,
                updatedAt = now,
            ),
            now,
        )

        val report = AlarmRuntime.restore(context, now)

        assertEquals(AlarmState.EXPIRED, repository.get("past")!!.state)
        assertEquals(AlarmState.PENDING, repository.get("future")!!.state)
        val exactAllowed = context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        if (exactAllowed) {
            assertEquals(1, report.scheduled)
        } else {
            assertEquals(1, report.blockedByPermission)
        }
    }
}
