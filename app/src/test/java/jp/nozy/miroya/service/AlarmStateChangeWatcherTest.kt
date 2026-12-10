package jp.nozy.miroya.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 端末モード・DND・ロック解除の変化を受け取る監視（AC15 / AC2）。
 *
 * 発火中に振動を抑える設定へ移ったら即座に再判定し、再生中の振動を打ち切れるようにする。
 */
class AlarmStateChangeWatcherTest {

    private class FakeRegistration : WatcherRegistration {
        var cancelled = false
            private set

        override fun cancel() {
            cancelled = true
        }
    }

    private class FakeRegistrar : ReceiverRegistrar {
        var actions: List<String>? = null
        var onReceive: ((String?) -> Unit)? = null
        var registrations = 0
            private set
        var lastRegistration: FakeRegistration? = null

        override fun register(actions: List<String>, onReceive: (String?) -> Unit): WatcherRegistration {
            registrations += 1
            this.actions = actions
            this.onReceive = onReceive
            return FakeRegistration().also { lastRegistration = it }
        }

        /** システムから届いたことにする。 */
        fun deliver(action: String?) {
            onReceive?.invoke(action)
        }
    }

    private val registrar = FakeRegistrar()
    private var conditionsChanged = 0
    private var userPresent = 0
    private val watcher = AlarmStateChangeWatcher(
        registrar = registrar,
        onConditionsChanged = { conditionsChanged += 1 },
        onUserPresent = { userPresent += 1 },
    )

    @Test
    fun startRegistersModeDndAndUnlockActions() {
        watcher.start()

        val actions = registrar.actions
        assertNotNull(actions)
        assertEquals(1, registrar.registrations)
        assertTrue(actions!!.contains(AlarmStateChangeWatcher.ACTION_RINGER_MODE_CHANGED))
        assertTrue(actions.contains(AlarmStateChangeWatcher.ACTION_INTERRUPTION_FILTER_CHANGED))
        assertTrue(actions.contains(AlarmStateChangeWatcher.ACTION_USER_PRESENT))
    }

    @Test
    fun ringerModeChangeRechecksVibrationConditions() {
        watcher.start()

        registrar.deliver(AlarmStateChangeWatcher.ACTION_RINGER_MODE_CHANGED)

        assertEquals(1, conditionsChanged)
        assertEquals(0, userPresent)
    }

    @Test
    fun interruptionFilterChangeRechecksVibrationConditions() {
        watcher.start()

        registrar.deliver(AlarmStateChangeWatcher.ACTION_INTERRUPTION_FILTER_CHANGED)

        assertEquals(1, conditionsChanged)
    }

    @Test
    fun unlockRefreshesTheOverlay() {
        // AC2: ロック解除後に B を出せる状態になったら表示し直す。
        watcher.start()

        registrar.deliver(AlarmStateChangeWatcher.ACTION_USER_PRESENT)

        assertEquals(1, userPresent)
        assertEquals(0, conditionsChanged)
    }

    @Test
    fun unknownActionChangesNothing() {
        watcher.start()

        registrar.deliver("android.intent.action.SOMETHING_ELSE")
        registrar.deliver(null)

        assertEquals(0, conditionsChanged)
        assertEquals(0, userPresent)
    }

    @Test
    fun startTwiceRegistersOnlyOnce() {
        watcher.start()
        watcher.start()

        assertEquals(1, registrar.registrations)
    }

    @Test
    fun stopUnregistersAndIgnoresLaterEvents() {
        watcher.start()
        val registration = registrar.lastRegistration!!

        watcher.stop()

        assertTrue(registration.cancelled)
        registrar.deliver(AlarmStateChangeWatcher.ACTION_RINGER_MODE_CHANGED)
        assertEquals("登録解除後の通知では再判定しない", 0, conditionsChanged)
    }

    @Test
    fun stopWithoutStartIsSafe() {
        watcher.stop()

        assertEquals(0, registrar.registrations)
    }
}
