package com.workoutwarden.celebration

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.celebration.characters.CAPI
import com.workoutwarden.celebration.characters.MOCHI
import com.workoutwarden.celebration.characters.NAMI
import com.workoutwarden.celebration.characters.NAMI_CLOSE
import com.workoutwarden.celebration.characters.TARO
import org.junit.Test
import org.junit.runner.RunWith

/** The Kotlin art against golden.json (kotlin/scripts/export-celebration-golden.ts, run on the
 * RN code). Robolectric only for org.json. */
@RunWith(AndroidJUnit4::class)
class CelebrationGoldenTest {
    @Test
    fun `taro matches RN`() = assertCharacter("taro", TARO)

    @Test
    fun `mochi matches RN`() = assertCharacter("mochi", MOCHI)

    @Test
    fun `capi matches RN`() = assertCharacter("capi", CAPI)

    @Test
    fun `nami matches RN`() = assertCharacter("nami", NAMI)

    @Test
    fun `nami close-up matches RN`() = assertCharacter("namiClose", NAMI_CLOSE)
}
