package com.workoutwarden.seeds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/** Until the Phase 6 cutover the RN seeds (src/seeds) are production data. This runs
 * the generator in --check mode against the *live* RN seeds: an RN-side edit (an
 * exercise renamed, a video added, a prescription changed) that nobody regenerated
 * fails here, instead of being silently reverted on the device at the cutover.
 * Skipped where src/seeds or node_modules are absent (fresh clone, post-cutover). */
class RnSeedsInSyncTest {
    @Test
    fun `generated Kotlin seeds match the live RN seeds`() {
        val root = File("../..").canonicalFile // unit tests run in kotlin/app
        val tsx = File(root, "node_modules/.bin/tsx")
        assumeTrue("no RN seeds or tsx here", tsx.canExecute() && File(root, "src/seeds").isDirectory)
        val proc = ProcessBuilder(tsx.path, "kotlin/scripts/gen-seeds.ts", "--check")
            .directory(root)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        assertTrue("gen-seeds --check timed out", proc.waitFor(60, TimeUnit.SECONDS))
        assertEquals(output, 0, proc.exitValue())
        assertTrue(output, output.contains("seeds in sync"))
    }
}
