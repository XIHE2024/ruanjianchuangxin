package com.xihe.daylens.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** 仅保存本机演示账号的数据。接入真实账号前需设计账号隔离与迁移。 */
@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val detail: String,
    val sourceText: String,
    val referenceTime: String,
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    // 用户选定的待办时刻（Unix 毫秒）。消息参考时间只用于核对来源。
    val scheduledAt: Long? = null,
    val location: String? = null,
    val timeHint: String? = null,
)

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks")
    fun observeAll(): Flow<List<TaskEntity>>

    @Insert
    suspend fun insert(tasks: List<TaskEntity>)

    @Query("UPDATE tasks SET done = :done WHERE id = :id")
    suspend fun setDone(id: String, done: Boolean)

    @Query("UPDATE tasks SET scheduledAt = :scheduledAt, timeHint = NULL WHERE id = :id")
    suspend fun reschedule(id: String, scheduledAt: Long?)

    @Delete
    suspend fun delete(task: TaskEntity)
}

@Database(entities = [TaskEntity::class], version = 3, exportSchema = false)
abstract class DayLensDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao

    companion object {
        @Volatile private var instance: DayLensDatabase? = null

        private val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN scheduledAt INTEGER")
            }
        }

        private val migration2To3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN location TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN timeHint TEXT")
            }
        }

        fun get(context: Context): DayLensDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                DayLensDatabase::class.java,
                "daylens-local.db",
            ).addMigrations(migration1To2, migration2To3).build().also { instance = it }
        }
    }
}
