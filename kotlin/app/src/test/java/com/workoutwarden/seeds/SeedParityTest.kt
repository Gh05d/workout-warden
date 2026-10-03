package com.workoutwarden.seeds

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Until the Phase 6 cutover the RN seeds (src/seeds) stay the production data.
 * rn-seeds.json is written by kotlin/scripts/gen-seeds.ts from them; this test
 * fails as soon as the Kotlin seeds and the RN seeds diverge. */
@RunWith(AndroidJUnit4::class)
class SeedParityTest {
    private val json = JSONObject(javaClass.getResource("/seeds/rn-seeds.json")!!.readText())

    @Test
    fun `revision matches RN`() = assertEquals(json.getInt("seedRevision"), SEED_REVISION)

    @Test
    fun `exercise catalogue matches RN`() {
        val rn = json.getJSONArray("exercises").objects().map {
            ExerciseSeed(it.getString("slug"), it.getString("name"), it.strOrNull("video"), it.strOrNull("description"))
        }
        assertEquals(rn, EXERCISES)
    }

    @Test
    fun `plans match RN`() {
        val rn = json.getJSONArray("plans").objects().map { p ->
            PlanSeed(
                slug = p.getString("slug"),
                name = p.getString("name"),
                description = p.strOrNull("description"),
                sessionTemplates = p.getJSONArray("session_templates").objects().map { t ->
                    SessionTemplateSeed(
                        t.getString("slug"),
                        t.getString("name"),
                        t.getJSONArray("exercises").objects().map { e ->
                            ExercisePrescription(
                                exerciseSlug = e.getString("exercise_slug"),
                                orderIndex = e.getInt("order_index"),
                                prescribedSets = e.getInt("prescribed_sets"),
                                prescribedReps = e.intOrNull("prescribed_reps"),
                                prescribedSeconds = e.intOrNull("prescribed_seconds"),
                                perSide = e.optBoolean("per_side", false),
                                asMaximum = e.optBoolean("as_maximum", false),
                                circuitIndex = e.intOrNull("circuit_index"),
                                circuitRounds = e.intOrNull("circuit_rounds"),
                                hint = e.strOrNull("hint"),
                            )
                        },
                    )
                },
                days = p.getJSONArray("days").objects().map { d ->
                    PlanDaySeed(d.getInt("day_index"), d.getString("session_template_slug"), d.strOrNull("weekday_label"))
                },
            )
        }
        assertEquals(rn, PLANS)
    }
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

private fun JSONObject.strOrNull(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null

private fun JSONObject.intOrNull(key: String): Int? = if (has(key) && !isNull(key)) getInt(key) else null
