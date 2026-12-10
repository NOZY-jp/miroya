package jp.nozy.miroya.domain

import java.time.Instant

/**
 * テスト用のメモリ内 [AlarmStorage]。本番実装（Room）と同じ契約を満たすことを前提にする。
 *
 * アラームの行と予約の行を分けて持ち、読み出し時に予約の状態を合成する（本番の SQLite と同じ考え方）。
 */
class InMemoryAlarmStorage : AlarmStorage {
    private val alarmRows = LinkedHashMap<String, Alarm>()
    private val occurrences = LinkedHashMap<String, AlarmOccurrence>()
    private var sequence = 0L

    /** 予約の登録順（同時刻の並び順）。 */
    private val registrationOrder = LinkedHashMap<String, Long>()

    /** 検証用: 論理削除を含む全行。 */
    fun allRows(): List<Alarm> = alarmRows.values.toList()

    override suspend fun alarms(includeDeleted: Boolean): List<Alarm> =
        alarmRows.values
            .filter { includeDeleted || it.deletedAt == null }
            .map { it.withStateFromOccurrence() }
            .sortedWith(
                compareBy<Alarm> { it.triggerAt }
                    .thenBy { registrationOrder[it.occurrenceId] ?: Long.MAX_VALUE },
            )

    override suspend fun alarm(id: String): Alarm? = alarmRows[id]?.withStateFromOccurrence()

    override suspend fun occurrence(occurrenceId: String): AlarmOccurrence? = occurrences[occurrenceId]

    override suspend fun upsertAlarm(alarm: Alarm, createdAt: Instant) {
        val existing = alarmRows[alarm.id]
        alarmRows[alarm.id] = if (existing == null) alarm else alarm.copy(state = existing.state)
        if (registrationOrder[alarm.occurrenceId] == null) {
            registrationOrder[alarm.occurrenceId] = sequence++
        }
    }

    override suspend fun upsertOccurrence(occurrence: AlarmOccurrence) {
        occurrences[occurrence.occurrenceId] = occurrence
        if (registrationOrder[occurrence.occurrenceId] == null) {
            registrationOrder[occurrence.occurrenceId] = sequence++
        }
    }

    private fun Alarm.withStateFromOccurrence(): Alarm =
        occurrences[occurrenceId]?.let { copy(state = it.state) } ?: this
}
