package tm.perde.core.midi.library

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

enum class ItemKind { Recording, Import }

/** A song the player recorded or imported. The notes live in a MIDI file next to the database. */
@Entity(tableName = "items")
data class LibraryItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: ItemKind,
    val title: String,
    val fileName: String,
    val createdAt: Long,
    val durationMs: Long,
    val noteCount: Int,
)

/** Best result of a song, keyed by the same id the game uses to open it. */
@Entity(tableName = "scores")
data class BestScore(
    @PrimaryKey val songId: String,
    val score: Int,
    val stars: Int,
    val accuracy: Int,
)

@Dao
internal interface LibraryDao {
    @Query("SELECT * FROM items ORDER BY createdAt DESC")
    fun items(): Flow<List<LibraryItem>>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun item(id: Long): LibraryItem?

    @Insert
    suspend fun insert(item: LibraryItem): Long

    @Query("UPDATE items SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String)

    @Query("DELETE FROM items WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM scores")
    fun scores(): Flow<List<BestScore>>

    @Query("SELECT * FROM scores WHERE songId = :songId")
    suspend fun score(songId: String): BestScore?

    @Upsert
    suspend fun upsert(score: BestScore)

    @Query("DELETE FROM scores WHERE songId = :songId")
    suspend fun deleteScore(songId: String)
}

@Database(entities = [LibraryItem::class, BestScore::class], version = 1, exportSchema = false)
internal abstract class LibraryDatabase : RoomDatabase() {
    abstract fun dao(): LibraryDao
}
