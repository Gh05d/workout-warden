package com.workoutwarden

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.annotation.VisibleForTesting
import com.workoutwarden.celebration.CelebrationAudio
import com.workoutwarden.celebration.Celebrations
import com.workoutwarden.data.exportDb
import com.workoutwarden.data.importDb
import com.workoutwarden.data.initDB
import com.workoutwarden.timer.TimerController
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * App-wide singletons. [initialize] is the startup gate: the only thing allowed to
 * hold the splash screen — never add network calls, the app must start offline.
 */
class AppContainer(
    private val helper: SQLiteOpenHelper,
    private val runInit: (SQLiteDatabase) -> Unit = { initDB(it) },
    /** Where every blocking DB call runs ([withDb] and the file operations). */
    val io: CoroutineDispatcher = Dispatchers.IO,
    /** The one global workout timer (state only; TimerEngine applies its platform side). */
    val timer: TimerController = TimerController(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)),
    /** Celebration clips + vibration (SoundPool in the app, Silent in tests by default). */
    val celebrationAudio: CelebrationAudio = CelebrationAudio.Silent,
    /** The one celebration on screen (state only; CelebrationHost renders it). */
    val celebrations: Celebrations = Celebrations(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)),
) {
    /** Raw connection for tests and single-threaded setup. App code goes through [withDb]:
     * an import closes, swaps and reopens the file, and only the lock keeps that from
     * happening under a running query (or a write landing in the replaced file). */
    @get:VisibleForTesting
    val db: SQLiteDatabase get() = helper.writableDatabase

    /** Readers and writers share the read side (SQLite serializes them itself); file-level
     * operations — init, import, export — take the write side and so run alone. */
    private val fileLock = ReentrantReadWriteLock()

    /** Every DB operation of the app: on [io], never during an import/export/init. */
    suspend fun <T> withDb(block: (SQLiteDatabase) -> T): T =
        withContext(io) { fileLock.read { block(helper.writableDatabase) } }

    private fun <T> exclusive(block: () -> T): T = fileLock.write(block)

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
            withContext(io) { exclusive { runInit(helper.writableDatabase) } }
            initialized = true
        }
    }

    /** Self-heal (Home): re-runs initDB even after a successful start. */
    suspend fun reinitialize() {
        initLock.withLock {
            withContext(io) { exclusive { runInit(helper.writableDatabase) } }
            initialized = true
        }
    }

    /** Exclusive, so no commit can change the file halfway through the copy. */
    suspend fun exportDatabase(out: OutputStream) {
        initLock.withLock { withContext(io) { exclusive { exportDb(helper, out) } } }
    }

    /** Throws [com.workoutwarden.data.ImportRejected] for a wrong file (live DB untouched). */
    suspend fun importDatabase(input: InputStream) {
        initLock.withLock {
            withContext(io) { exclusive { importDb(helper, input, runInit) } }
            initialized = true
        }
    }
}
