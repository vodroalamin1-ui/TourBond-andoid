package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.PendingSyncDao
import com.example.data.local.dao.TourBondDao
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.ContributionEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.JoinRequestEntity
import com.example.data.local.entity.MemberEntity
import com.example.data.local.entity.PendingSyncOperationEntity
import com.example.data.local.entity.SettlementEntity
import com.example.data.local.entity.TourEntity

object TourBondDatabaseMigrations {
    /**
     * Reserved explicit non-destructive migration scaffold for future schema changes.
     * Destructive migrations are strictly forbidden to protect user financial records and pending ops.
     */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Example non-destructive index or column migration would go here.
        }
    }

    val ALL_MIGRATIONS: Array<Migration> = emptyArray()
}

@Database(
    entities = [
        TourEntity::class,
        MemberEntity::class,
        JoinRequestEntity::class,
        ContributionEntity::class,
        ExpenseEntity::class,
        SettlementEntity::class,
        AuditLogEntity::class,
        PendingSyncOperationEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class TourBondDatabase : RoomDatabase() {
    abstract fun tourBondDao(): TourBondDao
    abstract fun pendingSyncDao(): PendingSyncDao

    companion object {
        private const val DATABASE_NAME = "tourbond_local.db"

        @Volatile
        private var instance: TourBondDatabase? = null

        fun getInstance(context: Context): TourBondDatabase {
            instance?.let { return it }
            synchronized(this) {
                instance?.let { return it }
                val created = Room.databaseBuilder(
                    context.applicationContext,
                    TourBondDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(*TourBondDatabaseMigrations.ALL_MIGRATIONS)
                    // Never enable fallbackToDestructiveMigration so financial history & pending ops are preserved.
                    .build()
                instance = created
                return created
            }
        }
    }
}
