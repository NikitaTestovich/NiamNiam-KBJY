package com.niamniam.kbjy.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

internal data class FavoriteKey(val kind: String, val recordId: String)

internal fun Food.favoriteKey(): FavoriteKey? {
    if (id > 0 && source != FoodSource.SHARED_CATALOG) return FavoriteKey("local", id.toString())
    return sourceRecordId?.takeIf { it.isNotBlank() }?.let { FavoriteKey(source.name, it) }
}

internal fun Food.isSavedCopyOf(original: Food): Boolean =
    id > 0 && source == original.source && sourceRecordId == original.sourceRecordId &&
        copy(id = 0, defaultPortion = null, defaultIsDrink = false) == original

@Entity(tableName = "favorites", primaryKeys = ["kind", "recordId"])
internal data class Favorite(@Embedded val key: FavoriteKey, val position: Int)

@Dao
internal interface FavoriteDao {
    @Query("SELECT kind, recordId FROM favorites ORDER BY position")
    fun observeKeys(): Flow<List<FavoriteKey>>

    @Query("SELECT * FROM favorites ORDER BY position")
    suspend fun ordered(): List<Favorite>

    @Insert
    suspend fun insert(row: Favorite)

    @Update
    suspend fun update(rows: List<Favorite>)

    @Query("DELETE FROM favorites WHERE kind = :kind AND recordId = :recordId")
    suspend fun remove(kind: String, recordId: String)

    @Transaction
    suspend fun setPinned(key: FavoriteKey, pinned: Boolean) {
        if (!pinned) return remove(key.kind, key.recordId)
        val rows = ordered()
        if (rows.none { it.key == key }) insert(Favorite(key, (rows.lastOrNull()?.position ?: -1) + 1))
    }

    @Transaction
    suspend fun move(key: FavoriteKey, delta: Int) {
        val rows = ordered().toMutableList()
        val from = rows.indexOfFirst { it.key == key }
        val to = from + delta
        if (from < 0 || from == to || to !in rows.indices) return
        rows.add(to, rows.removeAt(from))
        update(rows.mapIndexedNotNull { i, row -> if (i == row.position) null else row.copy(position = i) })
    }
}
