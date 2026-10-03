package com.workoutwarden.celebration

import android.content.Context
import android.provider.Settings

/** RN useReducedMotion: the system's "Remove animations" (animator duration scale 0). */
fun reducedMotion(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
