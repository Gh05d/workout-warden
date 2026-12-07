package com.workoutwarden.seeds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Writes the seed bundle to `app/build/seed-export/seeds.json` on every unit-test run. The web
 * version (`~/Code/warden-web`, `bun scripts/import-seeds.ts`) takes its plans from that file,
 * so the Kotlin seeds stay the only place plans are edited.
 */
class SeedExportTest {
    @Test
    fun `writes the seed bundle as JSON`() {
        val out = File("build/seed-export/seeds.json")
        out.parentFile.mkdirs()
        out.writeText(seedBundleJson(SeedBundle.DEFAULT, SEED_REVISION))
        assertTrue(out.readText().startsWith("{\"seedRevision\":$SEED_REVISION,"))
    }

    @Test
    fun `strings are escaped`() {
        assertEquals("\"a\\\"b\\\\c\\nd\\u0001\"", jsonString("a\"b\\c\nd\u0001"))
        assertEquals("null", jsonString(null))
    }
}

internal fun jsonString(s: String?): String {
    if (s == null) return "null"
    return buildString {
        append('"')
        for (c in s) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c < ' ' -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
        }
        append('"')
    }
}

private fun obj(vararg fields: Pair<String, String>) = fields.joinToString(",", "{", "}") { "${jsonString(it.first)}:${it.second}" }

private fun <T> arr(items: List<T>, item: (T) -> String) = items.joinToString(",", "[", "]", transform = item)

internal fun seedBundleJson(bundle: SeedBundle, seedRevision: Int): String = obj(
    "seedRevision" to "$seedRevision",
    "exercises" to arr(bundle.exercises) {
        obj("slug" to jsonString(it.slug), "name" to jsonString(it.name), "video" to jsonString(it.video), "description" to jsonString(it.description))
    },
    "plans" to arr(bundle.plans) { plan ->
        obj(
            "slug" to jsonString(plan.slug),
            "name" to jsonString(plan.name),
            "description" to jsonString(plan.description),
            "sessionTemplates" to arr(plan.sessionTemplates) { tpl ->
                obj(
                    "slug" to jsonString(tpl.slug),
                    "name" to jsonString(tpl.name),
                    "equipment" to arr(tpl.equipment, ::jsonString),
                    "exercises" to arr(tpl.exercises.sortedBy { it.orderIndex }) { ex ->
                        obj(
                            "exerciseSlug" to jsonString(ex.exerciseSlug),
                            "orderIndex" to "${ex.orderIndex}",
                            "prescribedSets" to "${ex.prescribedSets}",
                            "prescribedReps" to "${ex.prescribedReps}",
                            "prescribedSeconds" to "${ex.prescribedSeconds}",
                            "perSide" to "${ex.perSide}",
                            "asMaximum" to "${ex.asMaximum}",
                            "circuitIndex" to "${ex.circuitIndex}",
                            "circuitRounds" to "${ex.circuitRounds}",
                            "hint" to jsonString(ex.hint),
                        )
                    },
                )
            },
            "days" to arr(plan.days.sortedBy { it.dayIndex }) {
                obj("dayIndex" to "${it.dayIndex}", "sessionTemplateSlug" to jsonString(it.sessionTemplateSlug), "weekdayLabel" to jsonString(it.weekdayLabel))
            },
        )
    },
    "activities" to arr(bundle.activities) { obj("slug" to jsonString(it.slug), "name" to jsonString(it.name)) },
)
