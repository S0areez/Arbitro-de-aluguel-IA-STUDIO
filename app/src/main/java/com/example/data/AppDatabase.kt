package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProfileEntity::class,
        MatchEntity::class,
        MatchEventEntity::class,
        ReviewEntity::class,
        TransactionEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun matchDao(): MatchDao
    abstract fun matchEventDao(): MatchEventDao
    abstract fun reviewDao(): ReviewDao
    abstract fun transactionDao(): TransactionDao

    companion object {
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE matches ADD COLUMN pixBrCode TEXT")
                database.execSQL("ALTER TABLE matches ADD COLUMN pixBrCodeBase64 TEXT")
                database.execSQL("ALTER TABLE matches ADD COLUMN billingExpiresAt TEXT")
            }
        }

        // Placar (time do gol) e cronômetro persistido (início/fim da partida).
        // Validação ao vivo 2026-12-09: placar ausente e cronômetro 00:00
        // numa partida finalizada.
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE match_events ADD COLUMN team TEXT")
                database.execSQL("ALTER TABLE matches ADD COLUMN startedAtMillis INTEGER")
                database.execSQL("ALTER TABLE matches ADD COLUMN finishedAtMillis INTEGER")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "apito_database"
                ).addMigrations(MIGRATION_2_3, MIGRATION_3_4)
                    // Room contém cache recuperável; contas e partidas válidas vêm do Supabase.
                    // Versões antigas sem caminho de migração podem ser reconstruídas sem travar o app.
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
