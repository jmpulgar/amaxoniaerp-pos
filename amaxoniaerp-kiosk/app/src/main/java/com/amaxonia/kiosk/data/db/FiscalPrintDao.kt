package com.amaxonia.kiosk.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface FiscalPrintDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(print: FiscalPrint)

    @Query("SELECT * FROM fiscal_prints")
    suspend fun getAll(): List<FiscalPrint>

    @Query("SELECT * FROM fiscal_prints WHERE orderId = :orderId")
    suspend fun getByOrderId(orderId: String): FiscalPrint?

    @Query("DELETE FROM fiscal_prints WHERE orderId = :orderId")
    suspend fun delete(orderId: String)
}
