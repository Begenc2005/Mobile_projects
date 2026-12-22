package tm.perde.core.midi.library

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

/** What the player thinks of a song and when it was last opened. */
@Entity(tableName = "marks")
data class SongMark(
    @PrimaryKey val songId: String,
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
    @ColumnInfo(defaultValue = "0") val openedAt: Long = 0,
)

/** Time spent playing on one day, counted in days since 1970 in the player's own time zone. */
@Entity(tableName = "practice")
data class PracticeDay(
    @PrimaryKey val day: Long,
    val seconds: Long,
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

    @Query("SELECT * FROM marks")
    fun marks(): Flow<List<SongMark>>

    @Query("SELECT * FROM marks WHERE songId = :songId")
    suspend fun mark(songId: String): SongMark?

    @Upsert
    suspend fun upsert(mark: SongMark)

    @Query("DELETE FROM marks WHERE songId = :songId")
    suspend fun deleteMark(songId: String)

    @Query("SELECT * FROM practice ORDER BY day")
    fun practice(): Flow<List<PracticeDay>>

    @Query("SELECT * FROM practice WHERE day = :day")
    suspend fun practiceOn(day: Long): PracticeDay?

    @Upsert
    suspend fun upsert(day: PracticeDay)
}

/** Version 2 added favourites and the practice diary. */
internal val ADD_MARKS_AND_PRACTICE = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `marks` (`songId` TEXT NOT NULL, `favorite` INTEGER NOT NULL DEFAULT 0, " +
                "`openedAt` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`songId`))",
        )
        db.execSQL("CREATE TABLE IF NOT EXISTS `practice` (`day` INTEGER NOT NULL, `seconds` INTEGER NOT NULL, PRIMARY KEY(`day`))")
    }
}

@Database(
    entities = [LibraryItem::class, BestScore::class, SongMark::class, PracticeDay::class],
    version = 2,
    exportSchema = false,
)
internal abstract class LibraryDatabase : RoomDatabase() {
    abstract fun dao(): LibraryDao
}
