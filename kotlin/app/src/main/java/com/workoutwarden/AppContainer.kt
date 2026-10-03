package com.workoutwarden

import android.database.sqlite.SQLiteDatabase
import com.workoutwarden.data.initDB
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * App-wide singletons. [initialize] is the startup gate: the only thing allowed to
 * hold the splash screen — never add network calls, the app must start offline.
 */
class AppContainer(
    dbProvider: () -> SQLiteDatabase,
    private val runInit: (SQLiteDatabase) -> Unit = { initDB(it) },
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    val db: SQLiteDatabase by lazy(dbProvider)

    private val initLock = Mutex()

    @Volatile
    private var initialized = false

    /** Single-flight: concurrent callers (a StartupViewModel recreated during the
     * splash) wait for the one running init instead of starting a second seedDB.
     * No-op after success; a failure leaves it uninitialized, so retry runs again.
     * The blocking SQLite work runs on [io], never on the caller's (main) thread. */
    suspend fun initialize() {
        if (initialized) return
        initLock.withLock {
            if (initialized) return
            withContext(io) { runInit(db) }
            initialized = true
        }
    }
}
