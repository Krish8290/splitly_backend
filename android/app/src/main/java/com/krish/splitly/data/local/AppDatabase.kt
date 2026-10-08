package com.krish.splitly.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [GroupEntity::class, MemberEntity::class, ExpenseEntity::class,
        SplitEntity::class, OutboxEntity::class, SyncStateEntity::class],
    version = 1, exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao
}