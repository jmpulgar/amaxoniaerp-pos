package com.amaxonia.kiosk.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pending_payments")
data class PendingPayment(
    @PrimaryKey
    val orderId: String,
    val transactionId: String,
    val authCode: String,
    val reference: String,
    val last4: String,
    val brand: String,
    val amount: String,
    val status: String,
    val createdAt: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
    val lastError: String? = null,
    /** Payment method wire name (CARD / YAPPY). Added in schema v2. */
    @ColumnInfo(defaultValue = "CARD")
    val method: String = "CARD",
    /** Card payment method chosen on the kiosk (`caja_forma_pago.id_forma_pago`). Added in schema v3. */
    val paymentMethodId: Int? = null,
    /** Order number and charged amount as the customer saw them, to find the charge on the terminal. Schema v4. */
    val orderNumber: String? = null,
    val chargeText: String? = null,
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_SYNCED = "SYNCED"

        /** Written before the terminal is asked to charge; still here after a restart = the answer was lost. */
        const val STATUS_CHARGING = "CHARGING"

        /** Nobody knows whether the terminal charged; the staff has to check it. */
        const val STATUS_UNVERIFIED = "UNVERIFIED"
    }
}
