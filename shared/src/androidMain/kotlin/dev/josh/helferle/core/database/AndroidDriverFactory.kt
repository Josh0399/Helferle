package dev.josh.helferle.core.database

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

class AndroidDriverFactory(
    private val context: Context,
) : DriverFactory {
    override fun createDriver(): SqlDriver = AndroidSqliteDriver(HelferleDatabase.Schema, context, DATABASE_NAME)
}
