package jp.nozy.miroya.service

import jp.nozy.miroya.domain.Alarm
import java.time.Instant

/** 発火中の 1 件。[registeredAt] は同時刻の並び順（登録順）に使う。 */
data class FiringItem(
    val alarm: Alarm,
    val registeredAt: Instant,
)

/** 先頭（オーバーレイ B・振動の対象）の変化。 */
sealed interface ActiveChange {
    /** 先頭が決まった・入れ替わった。[previousOccurrenceId] は直前に表示していた予約。 */
    data class Promoted(val item: FiringItem, val previousOccurrenceId: String?) : ActiveChange

    /** 先頭がなくなった（最後の 1 件を停止した）。 */
    data class Cleared(val previousOccurrenceId: String?) : ActiveChange

    /** 先頭は変わらない（待機中の 1 件を足した・止めた）。 */
    data object Unchanged : ActiveChange
}

/**
 * 同時刻・近い時刻に発火したアラームの順次発火キュー（仕様 §4、AC8）。
 *
 * 並びは発火日時順、同時刻なら登録順。先頭 1 件だけがオーバーレイ B と振動の対象になる。
 * 状態を持たない純粋な順序管理で、表示や振動は呼び出し側（[AlarmForegroundCoordinator]）が行う。
 */
class AlarmFireQueue {

    private val items = mutableListOf<FiringItem>()

    /** オーバーレイ B と振動の対象。 */
    val active: FiringItem?
        get() = ordered().firstOrNull()

    /** 待機中の項目（先頭を除く、発火日時順）。 */
    val waiting: List<FiringItem>
        get() = ordered().drop(1)

    fun isEmpty(): Boolean = items.isEmpty()

    fun contains(occurrenceId: String): Boolean = items.any { it.alarm.occurrenceId == occurrenceId }

    /** 発火した 1 件を加える。先頭が変わったときだけ [ActiveChange.Promoted] を返す。 */
    fun add(item: FiringItem): ActiveChange {
        if (contains(item.alarm.occurrenceId)) return ActiveChange.Unchanged

        val previous = active?.alarm?.occurrenceId
        items += item
        val head = ordered().first()
        return if (head.alarm.occurrenceId != previous) {
            ActiveChange.Promoted(head, previous)
        } else {
            ActiveChange.Unchanged
        }
    }

    /** 停止した 1 件を取り除く。先頭だったときだけ次の 1 件を昇格する。 */
    fun remove(occurrenceId: String): ActiveChange {
        val removed = items.firstOrNull { it.alarm.occurrenceId == occurrenceId }
            ?: return ActiveChange.Unchanged
        val wasActive = active?.alarm?.occurrenceId == occurrenceId

        items.remove(removed)
        if (!wasActive) return ActiveChange.Unchanged

        val next = active
        return if (next == null) {
            ActiveChange.Cleared(occurrenceId)
        } else {
            ActiveChange.Promoted(next, occurrenceId)
        }
    }

    /** 検証用の並び（先頭から）。 */
    fun order(): List<FiringItem> = ordered()

    private fun ordered(): List<FiringItem> = items.sortedWith(
        compareBy<FiringItem> { it.alarm.triggerAt }
            .thenBy { it.registeredAt }
            .thenBy { it.alarm.occurrenceId },
    )
}
