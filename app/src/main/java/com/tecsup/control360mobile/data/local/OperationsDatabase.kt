package com.tecsup.control360mobile.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.tecsup.control360mobile.domain.Recent
import com.tecsup.control360mobile.domain.RecentKind
import java.io.File
import java.security.MessageDigest

@Entity(tableName = "snapshots", primaryKeys = ["scope", "key"], indices = [Index("scope", "savedAt")])
internal data class SnapshotEntity(val scope: String, val key: String, val json: String, val savedAt: Long)

@Entity(tableName = "recent_views", primaryKeys = ["scope", "kind", "id"], indices = [Index("scope", "seenAt")])
internal data class RecentEntity(
    val scope: String,
    val kind: String,
    val id: Long,
    val title: String,
    val seenAt: Long,
)

@Dao
internal interface CacheDao {
    @Query("SELECT * FROM snapshots WHERE scope = :scope AND `key` = :key")
    suspend fun snapshot(scope: String, key: String): SnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(snapshot: SnapshotEntity)

    @Query("""
        DELETE FROM snapshots WHERE scope = :scope AND `key` NOT IN
        (SELECT `key` FROM snapshots WHERE scope = :scope ORDER BY savedAt DESC, `key` LIMIT 120)
    """)
    suspend fun trimSnapshots(scope: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveRecent(recent: RecentEntity)

    @Query("SELECT * FROM recent_views WHERE scope = :scope ORDER BY seenAt DESC, id DESC LIMIT 20")
    suspend fun recent(scope: String): List<RecentEntity>

    @Query("""
        DELETE FROM recent_views WHERE scope = :scope AND rowid NOT IN
        (SELECT rowid FROM recent_views WHERE scope = :scope ORDER BY seenAt DESC, id DESC LIMIT 20)
    """)
    suspend fun trimRecent(scope: String)

    @Query("DELETE FROM snapshots")
    suspend fun clearSnapshots()

    @Query("DELETE FROM recent_views")
    suspend fun clearRecent()
}

@Database(entities = [SnapshotEntity::class, RecentEntity::class], version = 1, exportSchema = true)
internal abstract class OperationsDatabase : RoomDatabase() {
    abstract fun cache(): CacheDao

    companion object {
        fun create(context: Context): OperationsDatabase = Room.databaseBuilder(
            context.applicationContext,
            OperationsDatabase::class.java,
            File(context.noBackupFilesDir, "control360.db").absolutePath,
        ).build()
    }
}

internal class OperationsCache(private val db: OperationsDatabase) {
    suspend fun get(scope: String, key: String): SnapshotEntity? =
        db.cache().snapshot(scope, key.hash())?.takeIf { System.currentTimeMillis() - it.savedAt in 0..MAX_AGE }

    suspend fun put(scope: String, key: String, json: String) = db.withTransaction {
        db.cache().save(SnapshotEntity(scope, key.hash(), json, System.currentTimeMillis()))
        db.cache().trimSnapshots(scope)
    }

    suspend fun visit(scope: String, kind: RecentKind, id: Long, title: String) = db.withTransaction {
        db.cache().saveRecent(RecentEntity(scope, kind.name, id, title, System.currentTimeMillis()))
        db.cache().trimRecent(scope)
    }

    suspend fun recent(scope: String): List<Recent> = db.cache().recent(scope).map {
        Recent(RecentKind.valueOf(it.kind), it.id, it.title)
    }

    suspend fun clear() = db.withTransaction {
        db.cache().clearSnapshots()
        db.cache().clearRecent()
    }

    private fun String.hash(): String =
        MessageDigest.getInstance("SHA-256").digest(toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val MAX_AGE = 7L * 24 * 60 * 60 * 1000
    }
}
