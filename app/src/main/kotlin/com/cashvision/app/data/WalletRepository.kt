package com.cashvision.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Saves the wallet immediately after every note, undo, reset, manual edit, or confirmed payment.
 */
class WalletRepository(
  private val walletDao: WalletDao,
  private val transactionDao: TransactionDao? = null,
) {

  fun observeWallet(): Flow<WalletSnapshot> = walletDao.observeWallet().map { entity ->
    if (entity == null) {
      WalletSnapshot()
    } else {
      WalletSnapshot(
        balanceRupees = entity.balanceRupees,
        scannedNotes = WalletNotesCodec.decode(entity.notesCsv),
        updatedAtMillis = entity.updatedAtMillis,
      )
    }
  }

  fun observeTransactions(): Flow<List<TransactionEntity>> =
    transactionDao?.observeAll() ?: kotlinx.coroutines.flow.flowOf(emptyList())

  suspend fun clearHistory() {
    transactionDao?.clearAll()
  }

  suspend fun getWallet(): WalletSnapshot {
    val entity = walletDao.getWalletOnce() ?: return WalletSnapshot()
    return WalletSnapshot(
      balanceRupees = entity.balanceRupees,
      scannedNotes = WalletNotesCodec.decode(entity.notesCsv),
      updatedAtMillis = entity.updatedAtMillis,
    )
  }

  suspend fun saveSessionNotes(notes: List<Int>, baseBalanceRupees: Int = 0) {
    val entity = WalletStateEntity(
      id = WalletStateEntity.SINGLETON_ID,
      balanceRupees = baseBalanceRupees + notes.sum(),
      notesCsv = WalletNotesCodec.encode(notes),
      updatedAtMillis = System.currentTimeMillis(),
    )
    walletDao.upsertWallet(entity)
  }

  suspend fun setManualBalance(balanceRupees: Int) {
    val entity = WalletStateEntity(
      id = WalletStateEntity.SINGLETON_ID,
      balanceRupees = balanceRupees,
      notesCsv = "",
      updatedAtMillis = System.currentTimeMillis(),
    )
    walletDao.upsertWallet(entity)
  }

  suspend fun adjustManualBalance(deltaRupees: Int) {
    val current = getWallet()
    val updated = current.balanceRupees + deltaRupees
    val now = System.currentTimeMillis()
    walletDao.upsertWallet(
      WalletStateEntity(
        id = WalletStateEntity.SINGLETON_ID,
        balanceRupees = updated,
        notesCsv = "",
        updatedAtMillis = now,
      ),
    )
    transactionDao?.insert(
      TransactionEntity(
        timestampMillis = now,
        type = TransactionTypes.MANUAL_ADJUST,
        balanceBeforeRupees = current.balanceRupees,
        balanceAfterRupees = updated,
        note = "Manual wallet adjustment",
      ),
    )
  }

  suspend fun applyPaymentBalance(newBalanceRupees: Int) {
    walletDao.upsertWallet(
      WalletStateEntity(
        id = WalletStateEntity.SINGLETON_ID,
        balanceRupees = newBalanceRupees,
        notesCsv = "",
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun recordPayment(
    billRupees: Int,
    paidRupees: Int,
    changeDueRupees: Int,
    changeReceivedRupees: Int,
    changeStatus: String,
    balanceBeforeRupees: Int,
    balanceAfterRupees: Int,
  ) {
    val now = System.currentTimeMillis()
    walletDao.upsertWallet(
      WalletStateEntity(
        id = WalletStateEntity.SINGLETON_ID,
        balanceRupees = balanceAfterRupees,
        notesCsv = "",
        updatedAtMillis = now,
      ),
    )
    transactionDao?.insert(
      TransactionEntity(
        timestampMillis = now,
        type = TransactionTypes.PAYMENT,
        billRupees = billRupees,
        paidRupees = paidRupees,
        changeDueRupees = changeDueRupees,
        changeReceivedRupees = changeReceivedRupees,
        changeStatus = changeStatus,
        balanceBeforeRupees = balanceBeforeRupees,
        balanceAfterRupees = balanceAfterRupees,
        note = "Confirmed payment",
      ),
    )
  }

  suspend fun resetWallet() {
    val current = getWallet()
    val now = System.currentTimeMillis()
    walletDao.upsertWallet(
      WalletStateEntity(
        id = WalletStateEntity.SINGLETON_ID,
        balanceRupees = 0,
        notesCsv = "",
        updatedAtMillis = now,
      ),
    )
    if (current.balanceRupees != 0) {
      transactionDao?.insert(
        TransactionEntity(
          timestampMillis = now,
          type = TransactionTypes.WALLET_RESET,
          balanceBeforeRupees = current.balanceRupees,
          balanceAfterRupees = 0,
          note = "Wallet reset",
        ),
      )
    }
  }
}
