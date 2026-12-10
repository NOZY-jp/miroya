package jp.nozy.miroya.service

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import jp.nozy.miroya.alarm.AlarmRuntime
import jp.nozy.miroya.data.AlarmRepositories
import jp.nozy.miroya.data.MiroyaDatabase
import jp.nozy.miroya.data.RoomAlarmStorage
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.notification.SystemAlarmNotifier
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
 * 発火中だけ動く前面サービス（§2・§3・§5.1）。
 *
 * 発火で前面サービスが立ち、通知 A と並んで動き、停止で消えることを確認する。
 */
@RunWith(AndroidJUnit4::class)
class AlarmForegroundServiceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val triggerAt = Instant.parse("2026-12-10T03:00:00Z")
    private val alarm = Alarm(
        id = "alarm-1",
        occurrenceId = "occ-1",
        triggerAt = triggerAt,
        timeZone = ZoneId.of("Asia/Tokyo"),
        label = "くすり",
    )

    private var database: MiroyaDatabase? = null
    private lateinit var repository: AlarmRepository

    @Before
    fun setUp() {
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        val db = Room.inMemoryDatabaseBuilder(context, MiroyaDatabase::class.java).build()
        database = db
        repository = AlarmRepository.create(RoomAlarmStorage(db.alarmDao()))
        AlarmRepositories.overrideForTest(repository)
        manager.cancelAll()
    }

    @After
    fun tearDown() {
        context.stopService(Intent(context, AlarmForegroundService::class.java))
        AlarmRepositories.overrideForTest(null)
        database?.close()
    }

    private fun serviceNotification() = manager.activeNotifications.firstOrNull {
        it.id == AlarmForegroundService.NOTIFICATION_ID
    }

    private fun alarmNotification(occurrenceId: String) = manager.activeNotifications.firstOrNull {
        it.id == SystemAlarmNotifier.notificationIdFor(occurrenceId)
    }

    private fun await(timeoutMillis: Long = 5_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(50)
        }
        return condition()
    }

    @Test
    fun serviceRunsInForegroundWithSilentNotification() {
        context.startForegroundService(Intent(context, AlarmForegroundService::class.java))

        assertTrue(await { serviceNotification() != null })
        val posted = serviceNotification()!!
        assertEquals(SystemAlarmNotifier.CHANNEL_SERVICE, posted.notification.channelId)
        assertNull(posted.notification.sound)
    }

    @Test
    fun firingStartsServiceAndStoppingEndsBothNotifications() = runBlocking {
        repository.save(alarm, triggerAt)

        val handling = AlarmRuntime.fireUseCase(context).onAlarmFired(
            alarmId = alarm.id,
            occurrenceId = alarm.occurrenceId,
            triggerAt = triggerAt,
            now = triggerAt,
        )

        assertNotNull(handling)
        assertEquals(AlarmState.FIRING, repository.occurrence(alarm.occurrenceId)?.state)
        assertTrue(await { alarmNotification(alarm.occurrenceId) != null })
        assertTrue(await { serviceNotification() != null })

        AlarmRuntime.stopUseCase(context).stop(alarm.occurrenceId, triggerAt.plusSeconds(1))

        assertTrue(await { alarmNotification(alarm.occurrenceId) == null })
        assertTrue(await { serviceNotification() == null })
        assertEquals(AlarmState.STOPPED, repository.occurrence(alarm.occurrenceId)?.state)
    }

    @Test
    fun serviceNotificationChannelIsSilentAndLowImportance() {
        AlarmRuntime.notifier(context).ensureChannels()
        val channel = manager.getNotificationChannel(SystemAlarmNotifier.CHANNEL_SERVICE)

        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel!!.importance)
        assertNull(channel.sound)
        assertEquals(false, channel.shouldVibrate())
    }
}
