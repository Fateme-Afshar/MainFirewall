package com.amnpardaz.firewall.core.data.database.base

import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Update

/**
 * Base Data Access Object (DAO) providing generic CRUD operations.
 */
interface BaseDao<T : Any> {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: T): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<T>): List<Long>

    @Update
    suspend fun update(entity: T): Int

    @Update
    suspend fun updateAll(entities: List<T>): Int

    @Delete
    suspend fun delete(entity: T): Int
}
