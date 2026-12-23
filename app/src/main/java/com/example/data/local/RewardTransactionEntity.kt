package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "reward_transactions",
    indices = [Index(value = ["transactionKey"], unique = true)]
)
data class RewardTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionKey: String,
    val type: String,
    val title: String,
    val pointsDelta: Int,
    val verifiedServerSide: Boolean,
    val createdAtMillis: Long = System.currentTimeMillis()
)
