package jp.nozy.miroya.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [AlarmEntity::class, AlarmOccurrenceEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class MiroyaDatabase : RoomDatabase() {

    abstract fun alarmDao(): AlarmDao

    companion object {
        private const val DATABASE_NAME = "miroya.db"

        fun create(context: Context): MiroyaDatabase =
            Room.databaseBuilder(context.applicationContext, MiroyaDatabase::class.java, DATABASE_NAME)
                // v0.1 は端末内のローカル保存のみ。破壊的マイグレーションは使わない。
                .build()
    }
}
