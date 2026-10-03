package com.workoutwarden

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.workoutwarden.data.exportDb
import com.workoutwarden.data.importDb
import com.workoutwarden.data.initDB
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/**
 * App-wide singletons. [initialize] is the startup gate: the only thing allowed to
 * hold the splash screen — never add network calls, the app must start offline.
 */
class AppContainer(
    private val helper: SQLiteOpenHelper,
    private val runInit: (SQLiteDatabase) -> Unit = { initDB(it) },
    /** Where every blocking DB call runs (ViewModels use it too). */
    val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** The current connection. Always fetch it per operation: an import closes and
     * reopens the helper, so a cached reference would point at a closed database. */
    val db: SQLiteDatabase get() = helper.writableDatabase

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

    /** Self-heal (Home): re-runs initDB even after a successful start. */
    suspend fun reinitialize() {
        initLock.withLock {
            withContext(io) { runInit(db) }
            initialized = true
        }
    }

    suspend fun exportDatabase(out: OutputStream) {
        initLock.withLock { withContext(io) { exportDb(helper, out) } }
    }

    /** Throws [com.workoutwarden.data.ImportRejected] for a wrong file (live DB untouched). */
    suspend fun importDatabase(input: InputStream) {
        initLock.withLock {
            withContext(io) { importDb(helper, input, runInit) }
            initialized = true
        }
    }
}
