package dev.josh.helferle.feature.workout.strive

import androidx.compose.runtime.Composable

/** One result row of [SourceDatabase.query]; columns are read by position. */
interface SourceRow {
    fun string(column: Int): String?

    fun long(column: Int): Long?

    fun double(column: Int): Double?
}

/** Read access to the picked backup file. It is not a Helferle database, so there is no schema. */
interface SourceDatabase {
    fun <T> query(
        sql: String,
        map: (SourceRow) -> T,
    ): List<T>
}

/** The platform part of the import. */
interface StriveFiles {
    /** Returns a function that opens the system file picker. [onPicked] gets null if nothing was picked. */
    @Composable
    fun rememberPicker(onPicked: (String?) -> Unit): () -> Unit

    /** Opens the picked file, runs [block] and cleans up. */
    suspend fun <T> read(
        file: String,
        block: (SourceDatabase) -> T,
    ): T
}
