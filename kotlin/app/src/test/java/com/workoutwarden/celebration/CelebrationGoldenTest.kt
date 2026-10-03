package com.workoutwarden.celebration

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.celebration.characters.TARO
import org.junit.Test
import org.junit.runner.RunWith

/** The Kotlin art against golden.json (kotlin/scripts/export-celebration-golden.ts, run on the
 * RN code). Robolectric only for org.json. */
@RunWith(AndroidJUnit4::class)
class CelebrationGoldenTest {
    @Test
    fun `taro matches RN`() = assertCharacter("taro", TARO)
}
