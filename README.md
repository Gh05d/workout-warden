# Workout Warden

Offline Android app for strength + surf-conditioning training plans and a free activity log (surf, altinha, run, climb), with a calorie estimate and manga-sticker celebrations. Kotlin + Jetpack Compose, local SQLite.

## Build

    ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug
    bash scripts/fetch-celebration-sounds.sh   # optional: celebration clips (not redistributable, not in the repo)
    ./gradlew :app:assembleRelease

Requires JDK 17 and the Android SDK (compileSdk 37). Version 3.0.0 replaced the earlier React Native app (tag `rn-final`).

## Licences

Code: see `LICENSE`. Dela Gothic One (SFX font subset): SIL OFL, `licenses/OFL-DelaGothicOne.txt`. Material icons: Apache-2.0.
