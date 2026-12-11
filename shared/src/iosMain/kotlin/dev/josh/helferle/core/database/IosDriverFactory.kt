package dev.josh.helferle.core.database

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import dev.josh.helferle.core.database.DATABASE_NAME
import dev.josh.helferle.core.database.DriverFactory
import dev.josh.helferle.core.database.HelferleDatabase

class IosDriverFactory : DriverFactory {
    override fun createDriver(): SqlDriver = NativeSqliteDriver(HelferleDatabase.Schema, DATABASE_NAME)
}
