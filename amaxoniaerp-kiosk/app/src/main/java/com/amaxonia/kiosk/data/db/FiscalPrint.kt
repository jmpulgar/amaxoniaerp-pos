package com.amaxonia.kiosk.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A fiscal invoice sent to the printer whose number is not saved in Flow yet. Written before it is
 * sent, deleted once it is settled: a row found at startup is a print that was interrupted.
 */
@Entity(tableName = "fiscal_prints")
data class FiscalPrint(
    @PrimaryKey
    val orderId: String,
    /** `FiscalJob` without its commands: how to reach the printer and which counters to read. */
    val job: String,
    /** `FiscalAnswer`: everything the printer said so far. */
    val answer: String,
    /** The counters were read after printing; until then nothing else may be printed. */
    val countersRead: Boolean,
    /** Flow could not tell whether it was printed: somebody has to look at the paper. */
    val needsStaff: Boolean = false,
    val lastError: String? = null,
)
