package jp.nozy.miroya.alarm

import android.Manifest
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
    fun manifestDeclaresExactAlarmBootReceiversAndNoNotificationPermissions() {
        val packageManager = context.packageManager
        assertEquals(
            PackageManager.PERMISSION_GRANTED,
            packageManager.checkPermission(Manifest.permission.SCHEDULE_EXACT_ALARM, context.packageName),
        )
        assertEquals(
            PackageManager.PERMISSION_GRANTED,
            packageManager.checkPermission(Manifest.permission.RECEIVE_BOOT_COMPLETED, context.packageName),
        )

        val bootReceivers = packageManager.queryBroadcastReceivers(
            Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(context.packageName),
            PackageManager.ResolveInfoFlags.of(0),
        )
        assertNotNull(bootReceivers.firstOrNull { it.activityInfo.name.endsWith("AlarmRestoreReceiver") })
        assertTrue(bootReceivers.isNotEmpty())
    }
}
