package jp.nozy.miroya.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import jp.nozy.miroya.data.AlarmRepositories
import jp.nozy.miroya.data.MiroyaDatabase
import jp.nozy.miroya.data.RoomAlarmStorage
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId

/**
 * 通知 A の実機（AVD）確認（AC1 / AC3 / AC5 / AC9 / AC11）。
 *
 * チャンネルが無音・自動振動なしであること、発火ごとに個別通知が出て「停止」で 1 件だけ消えることを確認する。
 */
@RunWith(AndroidJUnit4::class)
class AlarmNotificationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifier = SystemAlarmNotifier(context)
    private val triggerAt = Instant.parse("2026-12-10T03:00:00Z")
    private val alarm = Alarm(
        id = "alarm-1",
        occurrenceId = "occ-1",
        triggerAt = triggerAt,
        timeZone = ZoneId.of("Asia/Tokyo"),
        label = "くすり",
    )

    private var database: MiroyaDatabase? = null
    private var repository: AlarmRepository? = null

    @Before
    fun setUp() {
        notifier.ensureChannels()
        manager.cancelAll()
    }

    @After
    fun tearDown() {
        AlarmRepositories.overrideForTest(null)
        database?.close()
    }

    private fun grantNotificationPermission() {
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    }

    private fun useRepository(): AlarmRepository {
        val db = Room.inMemoryDatabaseBuilder(context, MiroyaDatabase::class.java).build()
        database = db
        val created = AlarmRepository.create(RoomAlarmStorage(db.alarmDao()))
        repository = created
        AlarmRepositories.overrideForTest(created)
        return created
    }

    private fun ourNotification(occurrenceId: String): android.service.notification.StatusBarNotification? =
        manager.activeNotifications.firstOrNull {
            it.id == SystemAlarmNotifier.notificationIdFor(occurrenceId)
        }

    private fun awaitNotification(
        occurrenceId: String,
        present: Boolean,
        timeoutMillis: Long = 5_000,
    ): android.service.notification.StatusBarNotification? {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            val current = ourNotification(occurrenceId)
            if ((current != null) == present) return current
            Thread.sleep(50)
        }
        return ourNotification(occurrenceId)
    }

    private fun awaitState(repository: AlarmRepository, occurrenceId: String, expected: AlarmState) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            if (runBlocking { repository.occurrence(occurrenceId)?.state } == expected) return
            Thread.sleep(50)
        }
        assertEquals(expected, runBlocking { repository.occurrence(occurrenceId)?.state })
    }

    @Test
    fun fireChannelIsSilentAndHasNoAutomaticVibration() {
        // AC5: アプリから音を出さず、通知に音も自動振動も付けない。
        val channel = manager.getNotificationChannel(SystemAlarmNotifier.CHANNEL_FIRE)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel!!.importance)
        assertNull(channel.sound)
        assertFalse(channel.shouldVibrate())
        assertNull(channel.vibrationPattern)
    }

    @Test
    fun firedAlarmPostsIndividualNotificationWithStopAction() = runBlocking {
        grantNotificationPermission()

        notifier.post(alarm)

        val posted = awaitNotification(alarm.occurrenceId, present = true)
        assertNotNull(posted)
        assertEquals(SystemAlarmNotifier.CHANNEL_FIRE, posted!!.notification.channelId)
        assertEquals(Notification.CATEGORY_ALARM, posted.notification.category)
        assertNull(posted.notification.sound)

        val stopAction = posted.notification.actions?.firstOrNull {
            it.title == context.getString(jp.nozy.miroya.R.string.notification_stop)
        }
        assertNotNull(stopAction)
        assertNotNull(stopAction!!.actionIntent)
    }

    @Test
    fun stopActionStopsOnlyThatOccurrenceAndRemovesItsNotification() = runBlocking {
        // AC3 / AC11: 通知 A の「停止」は対応する 1 件だけを終了する。
        grantNotificationPermission()
        val repository = useRepository()
        val other = alarm.copy(id = "alarm-2", occurrenceId = "occ-2", triggerAt = triggerAt.plusSeconds(1))
        repository.save(alarm, triggerAt)
        repository.fire(alarm.occurrenceId, triggerAt, triggerAt)
        repository.save(other, triggerAt)
        repository.fire(other.occurrenceId, other.triggerAt, triggerAt)

        notifier.post(alarm)
        notifier.post(other)

        val action = awaitNotification(alarm.occurrenceId, present = true)!!
            .notification.actions!!.first()
        action.actionIntent.send()

        awaitState(repository, alarm.occurrenceId, AlarmState.STOPPED)
        assertNull(awaitNotification(alarm.occurrenceId, present = false))
        assertNotNull(awaitNotification(other.occurrenceId, present = true))
        assertEquals(AlarmState.FIRING, repository.occurrence(other.occurrenceId)?.state)
    }

    @Test
    fun repeatedStopKeepsTheSameResult() = runBlocking {
        grantNotificationPermission()
        val repository = useRepository()
        repository.save(alarm, triggerAt)
        repository.fire(alarm.occurrenceId, triggerAt, triggerAt)
        notifier.post(alarm)

        val action = awaitNotification(alarm.occurrenceId, present = true)!!
            .notification.actions!!.first()
        action.actionIntent.send()
        awaitState(repository, alarm.occurrenceId, AlarmState.STOPPED)

        action.actionIntent.send()
        Thread.sleep(300)

        assertEquals(AlarmState.STOPPED, repository.occurrence(alarm.occurrenceId)?.state)
        assertNull(awaitNotification(alarm.occurrenceId, present = false))
    }

    @Test
    fun notificationPathIsAvailableWhenPermissionAndChannelAreReady() = runBlocking {
        // AC9 / AC12: 経路の可否は通知権限とチャンネル状態から判定する。
        // 権限の実行中取消はプロセスを終了させるため、未許可時の判定は VibrationPolicyTest で固定する。
        grantNotificationPermission()
        notifier.ensureChannels()

        assertTrue(SystemNotificationAvailability(context).isNotificationPathAvailable())

        val channel = manager.getNotificationChannel(SystemAlarmNotifier.CHANNEL_FIRE)!!
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertTrue(channel.importance != NotificationManager.IMPORTANCE_NONE)
    }

    @Test
    fun notificationPermissionAndForegroundServiceAreDeclared() {
        val requested = context.packageManager
            .getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
            .requestedPermissions
            ?.toList()
            .orEmpty()

        assertTrue(Manifest.permission.POST_NOTIFICATIONS in requested)
        assertTrue(Manifest.permission.FOREGROUND_SERVICE in requested)
        assertTrue(Manifest.permission.FOREGROUND_SERVICE_SPECIAL_USE in requested)
        // 電池最適化の除外要求は使わない（§6）。
        assertTrue(Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS !in requested)
    }
}
