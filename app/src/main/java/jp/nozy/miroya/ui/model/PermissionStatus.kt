package jp.nozy.miroya.ui.model

/** 使えない経路の種類。バナーと S3 の案内で共通に使う。 */
enum class PermissionIssue {
    NOTIFICATIONS,
    NOTIFICATION_CHANNEL,
    EXACT_ALARM,
    OVERLAY,
}

/**
 * 権限と通知チャンネルの状態（仕様 §6、AC6 / AC9）。
 *
 * 「A の経路（通知）」「B の経路（重ねて表示）」を分けて持ち、両方使えないときは
 * 画面外で気づく手段が無いことを示す。
 */
data class PermissionStatus(
    val notificationsGranted: Boolean = false,
    val notificationChannelEnabled: Boolean = true,
    val exactAlarmGranted: Boolean = false,
    val overlayGranted: Boolean = false,
) {
    /** 通知 A を投稿できるか（`POST_NOTIFICATIONS` と通知チャンネルの両方）。 */
    val notificationRouteAvailable: Boolean
        get() = notificationsGranted && notificationChannelEnabled

    /** オーバーレイ B を出せるか。 */
    val overlayRouteAvailable: Boolean
        get() = overlayGranted

    /** 個別に案内する項目。通知とチャンネルは同じ経路の話なので、片方だけ出す。 */
    val issues: List<PermissionIssue>
        get() = buildList {
            if (!notificationsGranted) {
                add(PermissionIssue.NOTIFICATIONS)
            } else if (!notificationChannelEnabled) {
                add(PermissionIssue.NOTIFICATION_CHANNEL)
            }
            if (!exactAlarmGranted) add(PermissionIssue.EXACT_ALARM)
            if (!overlayGranted) add(PermissionIssue.OVERLAY)
        }

    /** A も B も使えない（画面外の通知手段が無い）。 */
    val noOutOfAppRoute: Boolean
        get() = !notificationRouteAvailable && !overlayRouteAvailable
}

/** S3 の 1 行。説明文は文字列リソースで持つ。 */
data class PermissionGuideRow(
    val issue: PermissionIssue,
    val done: Boolean,
)

/** S3 の並び（常に 3 権限）と、最初に案内すべき項目。 */
object PermissionGuide {

    fun rows(status: PermissionStatus): List<PermissionGuideRow> = listOf(
        PermissionGuideRow(PermissionIssue.NOTIFICATIONS, status.notificationRouteAvailable),
        PermissionGuideRow(PermissionIssue.EXACT_ALARM, status.exactAlarmGranted),
        PermissionGuideRow(PermissionIssue.OVERLAY, status.overlayGranted),
    )

    fun firstMissing(status: PermissionStatus): PermissionIssue? =
        rows(status).firstOrNull { !it.done }?.issue
}
