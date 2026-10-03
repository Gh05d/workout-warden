package com.workoutwarden.celebration

import com.workoutwarden.celebration.characters.CAPI
import com.workoutwarden.celebration.characters.MOCHI
import com.workoutwarden.celebration.characters.NAMI_CLOSE
import com.workoutwarden.celebration.characters.TARO
import org.junit.Assert.assertEquals
import org.junit.Test

class FinaleArtTest {
    @Test
    fun `the four panels are Taro, Mochi, Nami close-up, Capi with each one's first word`() {
        assertEquals(listOf(TARO, MOCHI, NAMI_CLOSE, CAPI), PANELS.map { it.spec.def })
        assertEquals(
            listOf(CharacterId.TARO, CharacterId.MOCHI, CharacterId.NAMI, CharacterId.CAPI).map { WORDS.getValue(it)[0] },
            PANELS.map { it.spec.word },
        )
    }

    @Test
    fun `tap hint stays hidden, then blinks every half second`() {
        assertEquals(0f, tapHintAlpha(WeekShow.STATS_T0 + 399), 0f)
        assertEquals(1f, tapHintAlpha(WeekShow.STATS_T0 + 400), 0f)
        assertEquals(0.25f, tapHintAlpha(WeekShow.STATS_T0 + 900), 0f)
        assertEquals(1f, tapHintAlpha(WeekShow.STATS_T0 + 1400), 0f)
    }

    @Test
    fun `confetti waits for its delay, then falls`() {
        val anim = CONFETTI.first().anim!!
        assertEquals(0.0, anim(0.0, 0.0).opacity, 0.0)
        assertEquals(1.0, anim(WeekShow.CONFETTI_T0 + 1300, 0.0).opacity, 0.0)
    }
}
