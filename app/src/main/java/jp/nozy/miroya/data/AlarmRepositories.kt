package jp.nozy.miroya.data

import android.content.Context
import androidx.annotation.VisibleForTesting
import jp.nozy.miroya.domain.AlarmRepository

/**
 * アプリから使う [AlarmRepository] の生成。DB は 1 プロセス 1 つを使い回す。
 */
object AlarmRepositories {
    @Volatile
    private var database: MiroyaDatabase? = null

    @Volatile
    private var override: AlarmRepository? = null

    fun get(context: Context): AlarmRepository {
        override?.let { return it }
        val db = database ?: synchronized(this) {
            database ?: MiroyaDatabase.create(context.applicationContext).also { database = it }
        }
        return AlarmRepository.create(RoomAlarmStorage(db.alarmDao()))
    }

    /** テスト（AVD）でレシーバーから使う DB を差し替える。null で解除。 */
    @VisibleForTesting
    fun overrideForTest(repository: AlarmRepository?) {
        override = repository
    }
}
