package dev.josh.helferle.feature.workout.strive

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class AndroidStriveFiles(
    private val context: Context,
) : StriveFiles {
    @Composable
    override fun rememberPicker(onPicked: (String?) -> Unit): () -> Unit {
        val launcher =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                onPicked(uri?.toString())
            }
        // Backup files have no reliable MIME type, so every file can be picked and is checked afterwards.
        return { launcher.launch(arrayOf("*/*")) }
    }

    /** SQLite needs a real file, so the picked document is copied to the cache and removed again. */
    override suspend fun <T> read(
        file: String,
        block: (SourceDatabase) -> T,
    ): T =
        withContext(Dispatchers.IO) {
            val copy = File.createTempFile("strive", ".db", context.cacheDir)
            try {
                val input = requireNotNull(context.contentResolver.openInputStream(Uri.parse(file)))
                input.use { source -> copy.outputStream().use { source.copyTo(it) } }
                // A file that is no database at all fails here or on the first query.
                try {
                    SQLiteDatabase
                        .openDatabase(
                            copy.path,
                            null,
                            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                        ).use { block(CursorSourceDatabase(it)) }
                } catch (_: SQLiteException) {
                    throw NotAStriveBackupException()
                }
            } finally {
                SQLiteDatabase.deleteDatabase(copy)
            }
        }
}

private class CursorSourceDatabase(
    private val database: SQLiteDatabase,
) : SourceDatabase {
    override fun <T> query(
        sql: String,
        map: (SourceRow) -> T,
    ): List<T> =
        database.rawQuery(sql, null).use { cursor ->
            val row = CursorRow(cursor)
            buildList { while (cursor.moveToNext()) add(map(row)) }
        }
}

private class CursorRow(
    private val cursor: Cursor,
) : SourceRow {
    override fun string(column: Int): String? = if (cursor.isNull(column)) null else cursor.getString(column)

    override fun long(column: Int): Long? = if (cursor.isNull(column)) null else cursor.getLong(column)

    override fun double(column: Int): Double? = if (cursor.isNull(column)) null else cursor.getDouble(column)
}
