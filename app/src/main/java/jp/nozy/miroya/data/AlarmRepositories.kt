package jp.nozy.miroya.data

import android.content.Context
import jp.nozy.miroya.domain.AlarmRepository

/**
 * アプリから使う [AlarmRepository] の生成。DB は 1 プロセス 1 つを使い回す。
 */
object AlarmRepositories {
    @Volatile
    private var database: MiroyaDatabase? = null

    fun get(context: Context): AlarmRepository {
        val db = database ?: synchronized(this) {
            database ?: MiroyaDatabase.create(context).also { database = it }
        }
        return AlarmRepository.create(RoomAlarmStorage(db.alarmDao()))
    }
}
