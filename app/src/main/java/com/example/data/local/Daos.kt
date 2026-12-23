package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface IpHistoryDao {
    @Query("SELECT * FROM ip_history ORDER BY checkedAtMillis DESC")
    fun getAllHistory(): Flow<List<IpHistoryEntity>>

    @Query("SELECT * FROM ip_history ORDER BY checkedAtMillis DESC LIMIT 1")
    suspend fun getLatest(): IpHistoryEntity?

    @Query("SELECT * FROM ip_history WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): IpHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: IpHistoryEntity): Long

    @Query("DELETE FROM ip_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM ip_history")
    suspend fun clearAll()
}

@Dao
interface RewardDao {
    @Query("SELECT * FROM reward_transactions ORDER BY createdAtMillis DESC")
    fun getAllTransactions(): Flow<List<RewardTransactionEntity>>

    @Query("SELECT COALESCE(SUM(pointsDelta), 0) FROM reward_transactions")
    fun getTotalPoints(): Flow<Int>

    @Query("SELECT COALESCE(SUM(pointsDelta), 0) FROM reward_transactions")
    suspend fun getTotalPointsOnce(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTransactionIfUnique(transaction: RewardTransactionEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM reward_transactions WHERE transactionKey = :key)")
    suspend fun existsByKey(key: String): Boolean
}
