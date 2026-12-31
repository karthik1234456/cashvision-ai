package com.cashvision.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
  @Query("SELECT * FROM transactions ORDER BY timestampMillis DESC, id DESC")
  fun observeAll(): Flow<List<TransactionEntity>>

  @Query("SELECT * FROM transactions ORDER BY timestampMillis DESC, id DESC")
  suspend fun getAllOnce(): List<TransactionEntity>

  @Insert
  suspend fun insert(entry: TransactionEntity): Long

  @Query("DELETE FROM transactions")
  suspend fun clearAll()
}
