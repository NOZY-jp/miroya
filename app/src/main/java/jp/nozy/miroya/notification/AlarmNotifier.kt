package jp.nozy.miroya.notification

import jp.nozy.miroya.domain.Alarm

/**
 * 発火中のアラームの通知 A（仕様 §2・§3、AC1 / AC11）。
 *
 * 1 回分の予約ごとに 1 件投稿し、その通知の「停止」は対応する 1 件だけを終了させる。
 * 再投稿による再催促・段階的な強調はしない（同じ `occurrence_id` の投稿は置き換わる）。
 */
interface AlarmNotifier {
    suspend fun post(alarm: Alarm)

    /** 停止した 1 件の通知を取り除く。重複しても結果は同じ（AC3）。 */
    suspend fun cancel(occurrenceId: String)
}
