package jp.nozy.miroya.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S1 の権限バナーと S3 の案内（仕様 §1・§6、AC6 / AC9 / AC12）。
 *
 * 使えない経路を個別に示し、A・B の両方が使えないときは画面外の手段が無いことを示す。
 */
class PermissionStatusTest {

    @Test
    fun reportsNothingWhenEverythingIsAllowed() {
        val status = PermissionStatus(
            notificationsGranted = true,
            notificationChannelEnabled = true,
            exactAlarmGranted = true,
            overlayGranted = true,
        )

        assertTrue(status.issues.isEmpty())
        assertTrue(status.notificationRouteAvailable)
        assertTrue(status.overlayRouteAvailable)
        assertFalse(status.noOutOfAppRoute)
    }

    @Test
    fun reportsEachDeniedPermissionSeparately() {
        val status = PermissionStatus(
            notificationsGranted = false,
            notificationChannelEnabled = true,
            exactAlarmGranted = false,
            overlayGranted = false,
        )

        assertEquals(
            listOf(PermissionIssue.NOTIFICATIONS, PermissionIssue.EXACT_ALARM, PermissionIssue.OVERLAY),
            status.issues,
        )
    }

    @Test
    fun reportsADisabledChannelAsItsOwnIssue() {
        // 通知が許可されていてもチャンネルがオフなら A は出ない。
        val status = PermissionStatus(
            notificationsGranted = true,
            notificationChannelEnabled = false,
            exactAlarmGranted = true,
            overlayGranted = true,
        )

        assertEquals(listOf(PermissionIssue.NOTIFICATION_CHANNEL), status.issues)
        assertFalse(status.notificationRouteAvailable)
    }

    @Test
    fun warnsWhenNeitherNotificationNorOverlayWorks() {
        // AC9: A も B も使えない = 画面外で気づく手段が無い。
        val status = PermissionStatus(
            notificationsGranted = false,
            notificationChannelEnabled = false,
            exactAlarmGranted = true,
            overlayGranted = false,
        )

        assertTrue(status.noOutOfAppRoute)
    }

    @Test
    fun doesNotWarnWhenTheOverlayStillWorks() {
        val status = PermissionStatus(
            notificationsGranted = false,
            notificationChannelEnabled = false,
            exactAlarmGranted = true,
            overlayGranted = true,
        )

        assertFalse(status.noOutOfAppRoute)
        assertTrue(status.overlayRouteAvailable)
    }

    @Test
    fun listsTheGuideRowsForEveryMissingPermission() {
        // S3: 未許可の項目だけを、説明付きで並べる。
        val status = PermissionStatus(
            notificationsGranted = false,
            notificationChannelEnabled = true,
            exactAlarmGranted = false,
            overlayGranted = true,
        )

        val rows = PermissionGuide.rows(status)

        // S3 は 3 権限を常に並べ、未許可のものに「許可する」を出す。
        assertEquals(
            listOf(PermissionIssue.NOTIFICATIONS, PermissionIssue.EXACT_ALARM, PermissionIssue.OVERLAY),
            rows.map { it.issue },
        )
        assertEquals(listOf(false, false, true), rows.map { it.done })
        assertEquals(PermissionIssue.NOTIFICATIONS, PermissionGuide.firstMissing(status))
    }

    @Test
    fun marksGrantedRowsInTheGuide() {
        // 許可済みでも説明は読めるようにし、状態を添える。
        val status = PermissionStatus(
            notificationsGranted = true,
            notificationChannelEnabled = true,
            exactAlarmGranted = true,
            overlayGranted = false,
        )

        val rows = PermissionGuide.rows(status)

        assertEquals(
            listOf(PermissionIssue.NOTIFICATIONS, PermissionIssue.EXACT_ALARM, PermissionIssue.OVERLAY),
            rows.map { it.issue },
        )
        assertEquals(listOf(true, true, false), rows.map { it.done })
        assertEquals(PermissionIssue.OVERLAY, PermissionGuide.firstMissing(status))
    }
}
