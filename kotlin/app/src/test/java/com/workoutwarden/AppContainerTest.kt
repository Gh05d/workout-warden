package com.workoutwarden

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.data.fetchPlans
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class AppContainerTest {
    private fun memoryDb(): SQLiteDatabase = SQLiteDatabase.create(null).also { it.setForeignKeyConstraintsEnabled(true) }

    @Test
    fun `initialize seeds the database with the real initDB`() = runBlocking {
        val container = AppContainer(dbProvider = ::memoryDb)
        container.initialize()
        assertEquals(listOf("surf", "surf-2", "strength"), fetchPlans(container.db).map { it.slug })
    }

    @Test
    fun `concurrent callers share one init run`() = runBlocking {
        val runs = AtomicInteger()
        val container = AppContainer(dbProvider = ::memoryDb, runInit = {
            runs.incrementAndGet()
            Thread.sleep(150) // long enough that the second caller arrives mid-run
        })
        (1..2).map { async(Dispatchers.Default) { container.initialize() } }.awaitAll()
        assertEquals(1, runs.get())
    }

    @Test
    fun `initialize is a no-op after success`() = runBlocking {
        val runs = AtomicInteger()
        val container = AppContainer(dbProvider = ::memoryDb, runInit = { runs.incrementAndGet() })
        container.initialize()
        container.initialize()
        assertEquals(1, runs.get())
    }

    @Test
    fun `a failed init runs again on retry`() {
        val runs = AtomicInteger()
        val container = AppContainer(dbProvider = ::memoryDb, runInit = {
            if (runs.incrementAndGet() == 1) error("disk full")
        })
        assertThrows(IllegalStateException::class.java) { runBlocking { container.initialize() } }
        runBlocking { container.initialize() }
        assertEquals(2, runs.get())
    }

    @Test
    fun `init runs off the calling thread`() = runBlocking {
        val caller = Thread.currentThread()
        var initThread: Thread? = null
        val container = AppContainer(dbProvider = ::memoryDb, runInit = { initThread = Thread.currentThread() })
        container.initialize()
        assertNotEquals(caller, initThread)
    }
}
