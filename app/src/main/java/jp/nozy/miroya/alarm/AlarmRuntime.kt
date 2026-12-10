package jp.nozy.miroya.alarm

import android.content.Context
import jp.nozy.miroya.data.AlarmRepositories
import jp.nozy.miroya.domain.AlarmRepository
import java.time.Instant

/**
 * Android 側の部品（レシーバー・画面）が使う組み立て。ドメインの規則は各クラスに置いたまま、ここで結線する。
 */
object AlarmRuntime {

    fun repository(context: Context): AlarmRepository = AlarmRepositories.get(context)

    fun scheduler(context: Context): AlarmScheduler =
        AlarmScheduler(SystemAlarmClockGateway(context.applicationContext))

    fun scheduleCoordinator(context: Context): AlarmScheduleCoordinator =
        AlarmScheduleCoordinator(repository(context), scheduler(context))

    fun restorer(context: Context): AlarmRestorer = AlarmRestorer(repository(context), scheduler(context))

    fun fireUseCase(
        context: Context,
        coordinator: AlarmFireCoordinator = NoOpAlarmFireCoordinator,
    ): AlarmFireUseCase = AlarmFireUseCase(repository(context), coordinator)

    /** 再起動・権限回復・アプリ復帰時の復元。 */
    suspend fun restore(context: Context, now: Instant): RestoreReport =
        restorer(context).restore(now)
}
