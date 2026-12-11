package dev.josh.helferle.core.database

import app.cash.sqldelight.db.SqlDriver

const val DATABASE_NAME = "helferle.db"

fun interface DriverFactory {
    fun createDriver(): SqlDriver
}

fun createDatabase(driverFactory: DriverFactory): HelferleDatabase = HelferleDatabase(driverFactory.createDriver())
