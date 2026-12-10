package jp.nozy.miroya.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * 動的レシーバーの実登録（AC15）。
 *
 * 本番と同じ [ContextReceiverRegistrar] を使い、登録・受信・解除が実際に動くことを確認する。
 * 保護ブロードキャスト（端末モード変更・DND 変更）は直接送れないため、テスト用の action で経路を確認する。
 */
@RunWith(AndroidJUnit4::class)
class AlarmStateChangeWatcherRegistrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val action = "jp.nozy.miroya.test.STATE_CHANGED"

    private fun await(timeoutMillis: Long = 5_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(50)
        }
        return condition()
    }

    private fun send() {
        context.sendBroadcast(Intent(action).setPackage(context.packageName))
    }

    @Test
    fun registersReceivesAndUnregisters() {
        val received = AtomicInteger()
        val watcher = AlarmStateChangeWatcher(
            registrar = ContextReceiverRegistrar(context, actions = listOf(action)),
            onConditionsChanged = { received.incrementAndGet() },
            actions = listOf(action),
        )

        watcher.start()
        send()
        assertTrue("動的レシーバーで受信できていない", await { received.get() == 1 })

        watcher.stop()
        send()
        Thread.sleep(500)
        assertEquals("解除後も受信している", 1, received.get())
    }

    @Test
    fun receivesASystemStyleBroadcastFromAnotherUid() {
        // Android 14 の USER_PRESENT は SystemUI など別アプリ UID から届く。
        // NOT_EXPORTED のままだとロック解除を拾えず、B を再表示できない。
        val received = AtomicInteger()
        val watcher = AlarmStateChangeWatcher(
            registrar = ContextReceiverRegistrar(context, actions = listOf(action)),
            onConditionsChanged = { received.incrementAndGet() },
            actions = listOf(action),
        )

        watcher.start()
        try {
            // 別アプリ UID（テスト APK）から送る。NOT_EXPORTED のままだと届かない。
            val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(
                "run-as ${context.packageName}.test /system/bin/am broadcast --user 0 " +
                    "-a $action -p ${context.packageName}",
            )
            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
            assertTrue("別 UID からのブロードキャストを受信できていない", await { received.get() >= 1 })
        } finally {
            watcher.stop()
        }
    }

    @Test
    fun stopTwiceIsSafe() {
        val watcher = AlarmStateChangeWatcher(
            registrar = ContextReceiverRegistrar(context, actions = listOf(action)),
            onConditionsChanged = {},
            actions = listOf(action),
        )
        watcher.start()
        watcher.stop()
        watcher.stop()
    }

    @Test
    fun foregroundServiceIsDeclaredAsSpecialUse() {
        val info = context.packageManager.getServiceInfo(
            ComponentName(context, AlarmForegroundService::class.java),
            0,
        )

        assertNotNull(info)
        assertTrue(
            "前面サービスの種別が specialUse でない",
            info.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE != 0,
        )
    }
}
