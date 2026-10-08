package com.krish.splitly.data.local

import androidx.room.*

@Entity(tableName = "expense_groups")
data class GroupEntity(@PrimaryKey val id: String, val name: String)

@Entity(tableName = "members", primaryKeys = ["groupId", "userId"])
data class MemberEntity(val groupId: String, val userId: String, val name: String)

@Entity(tableName = "expenses")
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val payerId: String,
    val amountMinor: Long,
    val currency: String,
    val description: String,
    val version: Int,
    val deleted: Boolean,
    val pending: Boolean,
    val createdAt: Long
)

@Entity(tableName = "splits", primaryKeys = ["expenseId", "userId"])
data class SplitEntity(val expenseId: String, val userId: String, val shareMinor: Long)

@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val method: String,
    val path: String,
    val body: String?
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(@PrimaryKey val groupId: String, val lastSeq: Long)