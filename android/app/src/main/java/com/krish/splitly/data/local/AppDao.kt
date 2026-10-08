package com.krish.splitly.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
abstract class AppDao {
    @Query("SELECT * FROM expense_groups ORDER BY name")
    abstract fun observeGroups(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM members WHERE groupId = :g")
    abstract fun observeMembers(g: String): Flow<List<MemberEntity>>

    @Query("SELECT * FROM expenses WHERE groupId = :g AND deleted = 0 ORDER BY createdAt DESC")
    abstract fun observeExpenses(g: String): Flow<List<ExpenseEntity>>

    @Query("""SELECT * FROM splits WHERE expenseId IN
              (SELECT id FROM expenses WHERE groupId = :g AND deleted = 0)""")
    abstract fun observeSplits(g: String): Flow<List<SplitEntity>>

    @Query("SELECT * FROM expenses WHERE id = :id")
    abstract suspend fun getExpense(id: String): ExpenseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun upsertGroups(g: List<GroupEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun upsertMembers(m: List<MemberEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun upsertExpense(e: ExpenseEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertSplits(s: List<SplitEntity>)
    @Query("DELETE FROM splits WHERE expenseId = :id") abstract suspend fun deleteSplits(id: String)

    @Transaction
    open suspend fun applyExpense(e: ExpenseEntity, splits: List<SplitEntity>) {
        upsertExpense(e)
        deleteSplits(e.id)
        insertSplits(splits)
    }

    @Insert abstract suspend fun insertOutbox(o: OutboxEntity)
    @Query("SELECT * FROM outbox ORDER BY id") abstract suspend fun pendingOutbox(): List<OutboxEntity>
    @Query("DELETE FROM outbox WHERE id = :id") abstract suspend fun deleteOutbox(id: Long)

    @Query("SELECT lastSeq FROM sync_state WHERE groupId = :g") abstract suspend fun getSeq(g: String): Long?
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun setSeq(s: SyncStateEntity)
    @Query("SELECT id FROM expense_groups") abstract suspend fun groupIds(): List<String>
}