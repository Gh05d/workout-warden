package com.workoutwarden.celebration

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import java.util.Locale

// The same pre-order walk over a scene the RN-side exporter did, compared against its output.
// golden.json is the frozen 1:1 oracle of the RN art (exporter deleted with the RN code at the
// 3.0.0 cutover). Paths token by token (commands exact, numbers 1e-6 — JS and Kotlin print
// doubles differently), animated states within 1e-3.

val golden: JSONObject by lazy { JSONObject(object {}.javaClass.getResource("/celebration/golden.json")!!.readText()) }

data class GNode(val path: String, val layer: Layer)

fun flattenScene(groups: List<Pair<String, List<Layer>>>): List<GNode> {
    val out = ArrayList<GNode>()
    fun walk(layers: List<Layer>, prefix: String) {
        layers.forEachIndexed { i, l ->
            val p = "$prefix.$i"
            out += GNode(p, l)
            walk(l.children, p)
        }
    }
    for ((name, layers) in groups) walk(layers, name)
    return out
}

fun characterGroups(def: CharacterDef) = listOf("back" to def.back, "body" to def.body, "front" to def.front)

fun Color.hex(): String = String.format(Locale.ROOT, "#%06X", toArgb() and 0xFFFFFF)

private val TOKEN = Regex("[A-Za-z]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

fun assertPathEquals(msg: String, expected: String?, actual: String?) {
    if (expected == null || actual == null) {
        assertEquals(msg, expected, actual)
        return
    }
    val e = TOKEN.findAll(expected).map { it.value }.toList()
    val a = TOKEN.findAll(actual).map { it.value }.toList()
    assertEquals("$msg: token count\n  rn: $expected\n  kt: $actual", e.size, a.size)
    e.zip(a).forEachIndexed { i, (x, y) ->
        val xn = x.toDoubleOrNull()
        val yn = y.toDoubleOrNull()
        if (xn == null || yn == null) {
            assertEquals("$msg: token $i\n  rn: $expected\n  kt: $actual", x, y)
        } else {
            assertEquals("$msg: token $i\n  rn: $expected\n  kt: $actual", xn, yn, 1e-6)
        }
    }
}

private fun JSONObject.str(k: String): String? = if (isNull(k)) null else getString(k)

private fun JSONObject.num(k: String): Double? = if (isNull(k)) null else getDouble(k)

private fun assertNum(msg: String, e: Double?, a: Double?) {
    if (e == null || a == null) assertEquals(msg, e, a) else assertEquals(msg, e, a, 1e-9)
}

private fun assertSegs(at: String, j: JSONArray, segs: List<Seg>) {
    assertEquals("$at seg count", j.length(), segs.size)
    segs.forEachIndexed { i, s ->
        val g = j.getJSONObject(i)
        assertEquals("$at seg $i t0", g.getDouble("t0"), s.t0, 1e-9)
        assertEquals("$at seg $i t1", g.getDouble("t1"), s.t1, 1e-9)
        assertEquals("$at seg $i from", g.getDouble("from"), s.from, 1e-9)
        assertEquals("$at seg $i to", g.getDouble("to"), s.to, 1e-9)
        val e = g.getJSONArray("ease")
        assertEquals("$at seg $i ease", listOf(e.getDouble(0), e.getDouble(1), e.getDouble(2), e.getDouble(3)), listOf(s.ease.x1, s.ease.y1, s.ease.x2, s.ease.y2))
    }
}

fun assertShape(at: String, j: JSONObject, s: Shape) {
    assertPathEquals("$at d", j.getString("d"), s.d)
    assertEquals("$at fill", j.str("fill")?.uppercase(Locale.ROOT), s.fill?.hex())
    assertEquals("$at stroke", j.str("stroke")?.uppercase(Locale.ROOT), s.stroke?.hex())
    assertNum("$at sw", j.num("sw"), s.sw)
    assertEquals("$at cap", j.str("cap"), s.cap?.name?.lowercase(Locale.ROOT))
    assertEquals("$at join", j.str("join"), s.join?.name?.lowercase(Locale.ROOT))
    assertNum("$at opacity", j.num("opacity"), s.opacity)
    assertEquals("$at noOutline", j.getBoolean("noOutline"), s.noOutline)
    val dash = j.optJSONObject("dash")
    if (dash == null) {
        assertNull("$at dash", s.dash)
    } else {
        val d = checkNotNull(s.dash) { "$at dash missing" }
        assertEquals("$at dash on", dash.getDouble("on"), d.on, 1e-9)
        assertEquals("$at dash off", dash.getDouble("off"), d.off, 1e-9)
        assertEquals("$at dash speed", dash.getDouble("speed"), d.speed, 1e-9)
    }
    val trim = j.optJSONArray("trimEnd")
    if (trim == null) assertNull("$at trimEnd", s.trimEnd) else assertSegs("$at trimEnd", trim, checkNotNull(s.trimEnd) { "$at trimEnd missing" })
}

fun assertState(at: String, j: JSONObject, s: LayerState) {
    val tol = 1e-3
    assertEquals("$at opacity", j.getDouble("opacity"), s.opacity, tol)
    assertEquals("$at tx", j.getDouble("tx"), s.tx, tol)
    assertEquals("$at ty", j.getDouble("ty"), s.ty, tol)
    assertEquals("$at rot", j.getDouble("rot"), s.rot, tol)
    assertEquals("$at sx", j.getDouble("sx"), s.sx, tol)
    assertEquals("$at sy", j.getDouble("sy"), s.sy, tol)
    assertEquals("$at ox", j.getDouble("ox"), s.ox, tol)
    assertEquals("$at oy", j.getDouble("oy"), s.oy, tol)
}

fun assertScene(name: String, json: JSONObject, groups: List<Pair<String, List<Layer>>>) {
    val nodes = flattenScene(groups)
    val jNodes = json.getJSONArray("nodes")
    for (i in 0 until minOf(jNodes.length(), nodes.size)) {
        val j = jNodes.getJSONObject(i)
        val n = nodes[i]
        val at = "$name ${j.getString("path")}"
        assertEquals("$name: node $i path", j.getString("path"), n.path)
        assertEquals("$at animated", j.getBoolean("animated"), n.layer.anim != null)
        assertPathEquals("$at clip", if (j.isNull("clip")) null else j.getString("clip"), n.layer.clip)
        val shapes = j.getJSONArray("shapes")
        assertEquals("$at shape count", shapes.length(), n.layer.shapes.size)
        n.layer.shapes.forEachIndexed { k, s -> assertShape("$at shape $k", shapes.getJSONObject(k), s) }
    }
    assertEquals("$name: node count", jNodes.length(), nodes.size)
    val animated = nodes.filter { it.layer.anim != null }
    val samples = json.getJSONArray("samples")
    for (i in 0 until samples.length()) {
        val sample = samples.getJSONObject(i)
        val t = sample.getDouble("t")
        val c = sample.getDouble("clock")
        val states = sample.getJSONArray("states")
        assertEquals("$name: animated count", states.length(), animated.size)
        animated.forEachIndexed { k, n -> assertState("$name ${n.path} @t=$t clock=$c", states.getJSONObject(k), n.layer.anim!!(t, c)) }
    }
}

fun assertCharacter(id: String, def: CharacterDef) {
    val j = golden.getJSONObject("characters").getJSONObject(id)
    val bg = j.getJSONObject("bg")
    assertEquals("$id bg", bg.getString("color").uppercase(Locale.ROOT), def.bg.color.hex())
    assertEquals("$id dot", bg.getString("dot").uppercase(Locale.ROOT), def.bg.dot.hex())
    val sfx = j.getJSONObject("sfx")
    assertEquals("$id sfx", listOf(sfx.getDouble("x"), sfx.getDouble("y"), sfx.getDouble("t0"), sfx.getDouble("size")), listOf(def.sfx.x, def.sfx.y, def.sfx.t0, def.sfx.size))
    assertEquals("$id sfx fill", sfx.getString("fill").uppercase(Locale.ROOT), def.sfx.fill.hex())
    assertScene(id, j, characterGroups(def))
}
