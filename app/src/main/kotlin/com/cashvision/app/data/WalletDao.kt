package com.cashvision.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WalletDao {
  @Query("SELECT * FROM wallet_state WHERE id = :id LIMIT 1")
  fun observeWallet(id: Int = WalletStateEntity.SINGLETON_ID): Flow<WalletStateEntity?>

  @Query("SELECT * FROM wallet_state WHERE id = :id LIMIT 1")
  suspend fun getWalletOnce(id: Int = WalletStateEntity.SINGLETON_ID): WalletStateEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertWallet(entity: WalletStateEntity)
}
