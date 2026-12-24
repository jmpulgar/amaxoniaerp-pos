package com.amaxonia.kiosk.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [PendingPayment::class, FiscalPrint::class], version = 5, exportSchema = false)
abstract class KioskDatabase : RoomDatabase() {
    abstract fun pendingPaymentDao(): PendingPaymentDao

    abstract fun fiscalPrintDao(): FiscalPrintDao

    companion object {
        const val DATABASE_NAME = "kiosk_database.db"

        /** v1 → v2: additive `method` column on the payment outbox; existing rows were card payments. */
        val MIGRATION_1_2: Migration =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `pending_payments` ADD COLUMN `method` TEXT NOT NULL DEFAULT 'CARD'")
                }
            }

        /** v2 → v3: nullable `paymentMethodId` (chosen card method); old rows keep the default card method. */
        val MIGRATION_2_3: Migration =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `pending_payments` ADD COLUMN `paymentMethodId` INTEGER")
                }
            }

        /** v3 → v4: what the staff needs to look a lost charge up on the terminal. */
        val MIGRATION_3_4: Migration =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `pending_payments` ADD COLUMN `orderNumber` TEXT")
                    db.execSQL("ALTER TABLE `pending_payments` ADD COLUMN `chargeText` TEXT")
                }
            }

        /** v4 → v5: fiscal invoices sent to the printer and not settled yet. */
        val MIGRATION_4_5: Migration =
            object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `fiscal_prints` (`orderId` TEXT NOT NULL, `job` TEXT NOT NULL, " +
                            "`answer` TEXT NOT NULL, `countersRead` INTEGER NOT NULL, `needsStaff` INTEGER NOT NULL, " +
                            "`lastError` TEXT, PRIMARY KEY(`orderId`))",
                    )
                }
            }

        /** Registers every schema migration; Room is never allowed to fall back to a destructive rebuild. */
        fun withMigrations(builder: RoomDatabase.Builder<KioskDatabase>): RoomDatabase.Builder<KioskDatabase> =
            builder.addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)

        fun build(context: Context): KioskDatabase {
            return withMigrations(
                Room.databaseBuilder(context.applicationContext, KioskDatabase::class.java, DATABASE_NAME),
            ).build()
        }
    }
}
