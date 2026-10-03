# Kotlin Rewrite — Phase 0: Foundation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A native Kotlin/Compose app in `kotlin/` that installs on the Pixel 7 **next to** the RN app (`com.workoutwarden.kt`), with the unified icon (WIDE crop of the splash image), system splash + full-screen Compose splash, Tactical theme tokens and a placeholder home screen.

**Architecture:** Separate Gradle project in `kotlin/` (doesn't touch `android/` or the RN code). One activity, `WardenApplication` holds an `AppContainer` whose `initialize()` is the only startup gate (no-op in Phase 0, `initDB()` in Phase 1). `StartupViewModel` turns the gate into `Loading/Ready/Failed`; the system splash stays while `Loading`, then the Compose splash runs, then the placeholder home.

**Tech Stack:** AGP 9.4.1 (built-in Kotlin, **no** `org.jetbrains.kotlin.android` plugin), Gradle 9.6.0, Kotlin 2.4.20 + Compose compiler plugin, Compose BOM 2026.09.00, `androidx.core:core-splashscreen` 1.2.0, lifecycle 2.11.0, JUnit 4 + kotlinx-coroutines-test 1.11.0, Python 3 + PIL for the icon script. This combination was verified on 2026-10-03 with a throwaway probe build (assembleDebug + unit test + splash theme green).

**Spec:** `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md` (sections "Phases", "Architecture", "Icon and splash").

## Global Constraints

- Directory: everything new lives under `kotlin/`; `android/`, `src/`, `assets/` stay **unchanged** (exception: root `.gitignore`, `CLAUDE.md`).
- `namespace`/`applicationId`: `com.workoutwarden`; debug build `applicationIdSuffix = ".kt"`, app label debug `Warden KT`, release `Workout Warden`.
- `minSdk = 24`, `compileSdk = 37`, `targetSdk = 36`, `jvmToolchain(17)`.
- `versionCode = 41`, `versionName = "3.0.0-dev.1"` (RN is at versionCode 40 / 2.2.19).
- Signing: debug **and** release with `kotlin/app/debug.keystore` (byte-identical copy of `android/app/debug.keystore`), alias `androiddebugkey`, passwords `android`. Cert SHA-256: `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c`.
- **Never install the Kotlin release APK on the phone** — it carries `com.workoutwarden` and would replace the RN app including its data. In Phase 0 only `assembleDebug` goes onto the device.
- Colors only through `WardenColors` (tokens 1:1 from `src/common/theme.ts`); no hex literals in composables (exception: `Color.White` as foreground, as in RN's `TacticalButton`).
- Look: square corners, ALL-CAPS labels with `letterSpacing` 1.4–2 sp.
- Startup: only `AppContainer.initialize()` may hold the splash (offline rule from CLAUDE.md).
- Gradle calls from the repo root: `kotlin/gradlew -p kotlin <task>`.
- Phone: `adb -s 34061FDH2005AW` (`~/Android/Sdk/platform-tools/adb`); the `install -r` message "failed: Performing Streamed Install" is normal — check via `dumpsys`.
- Commit trailer: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (use exactly this trailer, even if another reminder names a different model).

## Review Focus

1. **Release APK with the wrong key** → the Phase 6 cutover fails with a signature conflict. Pinned in Task 1 (apksigner digest = keystore digest) and Task 6 (digest = installed RN app).
2. **Debug app replaces the RN app** (missing `.kt` suffix) → RN data gone. Pinned in Task 6: both packages listed side by side, RN `versionName` still 2.2.19.
3. **Init error leaves the splash hanging forever** → app unusable. Pinned in Task 4 (Failed state, retry) and Task 5 (keep condition only on `Loading`).
4. **Rotation / dark-mode switch replays the splash** → annoying on every config change. Pinned in Task 5 (`configChanges` in the manifest + `rememberSaveable`) and in the Task 6 smoke test.
5. **Double tap on "Retry" starts two inits in parallel** → in Phase 1 that would be two concurrent `seedDB` runs. Pinned in Task 4 (retry ignored outside `Failed`).

---

## File Structure

```
kotlin/
  settings.gradle.kts            # repos, :app
  build.gradle.kts               # plugins apply false
  gradle.properties              # jvmargs, AndroidX
  gradle/libs.versions.toml      # version catalog (all versions in one place)
  gradle/wrapper/*               # copy from android/, URL → 9.6.0
  gradlew                        # copy from android/
  art/splash-master.png          # icon/splash source (copy of assets/splash.png)
  scripts/make-icons.py          # generates all icon/splash PNGs
  scripts/test_make_icons.py     # unittest for the script
  app/
    build.gradle.kts
    debug.keystore               # copy of android/app/debug.keystore
    src/main/AndroidManifest.xml
    src/main/java/com/workoutwarden/
      WardenApplication.kt       # holds AppContainer
      AppContainer.kt            # initialize() = startup gate
      MainActivity.kt            # splash install + Compose root
      startup/StartupViewModel.kt
      ui/theme/WardenColors.kt
      ui/theme/Theme.kt
      ui/components/TacticalButton.kt
      ui/splash/SplashSequence.kt  # pure choreography (testable)
      ui/splash/FullSplash.kt      # composable
      ui/startup/StartupErrorScreen.kt
      ui/home/PlaceholderHome.kt   # replaced in Phase 3
    src/main/res/values/{strings,colors,themes,ic_launcher_background}.xml
    src/main/res/mipmap-anydpi-v26/ic_launcher{,_round}.xml
    src/main/res/mipmap-*/…png, drawable-nodpi/splash_{icon,full}.png  # generated by make-icons.py
    src/debug/res/values/strings.xml
    src/test/java/com/workoutwarden/…Test.kt
```

---

### Task 1: Gradle skeleton, signing, debug suffix

**Files:**
- Create: `kotlin/settings.gradle.kts`, `kotlin/build.gradle.kts`, `kotlin/gradle.properties`, `kotlin/gradle/libs.versions.toml`, `kotlin/gradle/wrapper/gradle-wrapper.properties`, `kotlin/gradle/wrapper/gradle-wrapper.jar` (copy), `kotlin/gradlew` (copy), `kotlin/app/build.gradle.kts`, `kotlin/app/debug.keystore` (copy), `kotlin/app/src/main/AndroidManifest.xml`, `kotlin/app/src/main/java/com/workoutwarden/MainActivity.kt`, `kotlin/app/src/main/res/values/strings.xml`, `kotlin/app/src/debug/res/values/strings.xml`, `kotlin/app/src/test/java/com/workoutwarden/BuildSmokeTest.kt`
- Modify: `.gitignore` (root)

**Interfaces:**
- Produces: buildable module `:app`; version catalog aliases `libs.androidx.core.ktx`, `libs.androidx.core.splashscreen`, `libs.androidx.activity.compose`, `libs.androidx.lifecycle.viewmodel.compose`, `libs.androidx.lifecycle.runtime.compose`, `libs.compose.bom`, `libs.compose.ui`, `libs.compose.foundation`, `libs.compose.material3`, `libs.junit`, `libs.kotlinx.coroutines.test`; `BuildConfig.VERSION_NAME` (buildConfig enabled).

- [ ] **Step 1: Copy wrapper, gradlew and keystore**

```bash
mkdir -p kotlin/gradle/wrapper kotlin/app/src/main/java/com/workoutwarden kotlin/app/src/test/java/com/workoutwarden kotlin/app/src/main/res/values kotlin/app/src/debug/res/values
cp android/gradle/wrapper/gradle-wrapper.jar kotlin/gradle/wrapper/
cp android/gradle/wrapper/gradle-wrapper.properties kotlin/gradle/wrapper/
sed -i 's/gradle-9.3.1-bin/gradle-9.6.0-bin/' kotlin/gradle/wrapper/gradle-wrapper.properties
cp android/gradlew kotlin/gradlew && chmod +x kotlin/gradlew
cp android/app/debug.keystore kotlin/app/debug.keystore
cmp android/app/debug.keystore kotlin/app/debug.keystore && grep distributionUrl kotlin/gradle/wrapper/gradle-wrapper.properties
```

Expected: no `cmp` output, URL ends in `gradle-9.6.0-bin.zip`.

- [ ] **Step 2: Write the Gradle files**

`kotlin/settings.gradle.kts`:

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "workout-warden"
include(":app")
```

`kotlin/build.gradle.kts`:

```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
```

`kotlin/gradle.properties`:

```properties
org.gradle.jvmargs=-Xmx3g -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
```

`kotlin/gradle/libs.versions.toml`:

```toml
[versions]
agp = "9.4.1"
kotlin = "2.4.20"
composeBom = "2026.09.00"
activityCompose = "1.13.0"
coreKtx = "1.19.1"
splashscreen = "1.2.0"
lifecycle = "2.11.0"
junit = "4.13.2"
coroutines = "1.11.0"

[libraries]
androidx-core-ktx = { module = "androidx.core:core-ktx", version.ref = "coreKtx" }
androidx-core-splashscreen = { module = "androidx.core:core-splashscreen", version.ref = "splashscreen" }
androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activityCompose" }
androidx-lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
compose-ui = { module = "androidx.compose.ui:ui" }
compose-foundation = { module = "androidx.compose.foundation:foundation" }
compose-material3 = { module = "androidx.compose.material3:material3" }
junit = { module = "junit:junit", version.ref = "junit" }
kotlinx-coroutines-test = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test", version.ref = "coroutines" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
```

`kotlin/app/build.gradle.kts` (AGP 9 compiles Kotlin itself — do **not** add `org.jetbrains.kotlin.android`, and no `kotlinOptions {}` block):

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.workoutwarden"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.workoutwarden"
        minSdk = 24
        targetSdk = 36
        versionCode = 41
        versionName = "3.0.0-dev.1"
    }

    signingConfigs {
        // Same key the RN app has always been released with (android/app/debug.keystore).
        // The Phase 6 cutover installs over the RN app, which only works with this key.
        create("warden") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            // Lives next to the RN app on the phone until the cutover.
            applicationIdSuffix = ".kt"
            signingConfig = signingConfigs.getByName("warden")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("warden")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
```

- [ ] **Step 3: Manifest, strings, minimal activity**

`kotlin/app/src/main/AndroidManifest.xml` (theme temporarily the platform theme; Task 5 switches it to the splash theme):

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <application
        android:allowBackup="false"
        android:label="@string/app_name"
        android:theme="@android:style/Theme.Material.NoActionBar">
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```

`kotlin/app/src/main/res/values/strings.xml`:

```xml
<resources>
    <string name="app_name">Workout Warden</string>
</resources>
```

`kotlin/app/src/debug/res/values/strings.xml`:

```xml
<resources>
    <string name="app_name">Warden KT</string>
</resources>
```

`kotlin/app/src/main/java/com/workoutwarden/MainActivity.kt`:

```kotlin
package com.workoutwarden

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Text("Workout Warden ${BuildConfig.VERSION_NAME}") }
    }
}
```

- [ ] **Step 4: Write a smoke test that pins the build identity**

`kotlin/app/src/test/java/com/workoutwarden/BuildSmokeTest.kt`:

```kotlin
package com.workoutwarden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildSmokeTest {
    @Test
    fun `debug build lives next to the RN app`() {
        // Unit tests run against the debug variant: the .kt suffix keeps the
        // RN app (com.workoutwarden) and its warden.db untouched.
        assertEquals("com.workoutwarden.kt", BuildConfig.APPLICATION_ID)
    }

    @Test
    fun `version is above the last RN release`() {
        // RN shipped versionCode 40; the cutover install must be an upgrade.
        assertTrue("versionCode ${BuildConfig.VERSION_CODE}", BuildConfig.VERSION_CODE > 40)
    }
}
```

- [ ] **Step 5: Root `.gitignore` for Kotlin 2.x project caches**

Append to the root `.gitignore` (`build/`, `.gradle`, `local.properties` are already covered; Kotlin 2.x additionally creates `.kotlin/`):

```
# Kotlin 2.x compiler caches (kotlin/ Gradle project)
.kotlin/
```

- [ ] **Step 6: Build and test**

```bash
echo "sdk.dir=$HOME/Android/Sdk" > kotlin/local.properties
kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

Expected: `BUILD SUCCESSFUL`; on the first run Gradle 9.6.0 and the SDK platform 37 are downloaded (minutes). Result in `kotlin/app/build/test-results/testDebugUnitTest/TEST-com.workoutwarden.BuildSmokeTest.xml` with `tests="2" failures="0"`.

- [ ] **Step 7: Verify the release signature against the RN key**

```bash
~/Android/Sdk/build-tools/36.0.0/apksigner verify --print-certs kotlin/app/build/outputs/apk/release/app-release.apk | grep 'SHA-256'
```

Expected: `Signer #1 certificate SHA-256 digest: fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c`. Any other value = stop, fix the signing config. **Do not install this APK.**

- [ ] **Step 8: Commit**

```bash
git add .gitignore kotlin/settings.gradle.kts kotlin/build.gradle.kts kotlin/gradle.properties kotlin/gradle kotlin/gradlew kotlin/app/build.gradle.kts kotlin/app/debug.keystore kotlin/app/src
git status --short kotlin/
git commit -m "feat(kotlin): Gradle skeleton with RN signing key and .kt debug suffix

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

(`git status` check before the commit: only `A ` lines; `kotlin/local.properties`, `kotlin/.gradle/`, `kotlin/.kotlin/`, `kotlin/app/build/` must **not** appear — they are covered by `.gitignore`. If one shows up as `??`: extend `.gitignore` instead of staging it.)

---

### Task 2: Theme tokens + TacticalButton

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/theme/WardenColors.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/theme/Theme.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/components/TacticalButton.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/theme/WardenColorsTest.kt`

**Interfaces:**
- Produces: `object WardenColors` with `primary, primaryDeep, secondary, ink, inkSoft, paper, cream, rule, muted, faint, ghost, warn, warnBg, hintAccent: Color` and `val byName: Map<String, Color>`; `@Composable fun WardenTheme(content: @Composable () -> Unit)`; `enum class TacticalVariant(val bg: Color, val fg: Color) { Primary, Dark, Green, Outline }`; `@Composable fun TacticalButton(title: String, onClick: () -> Unit, modifier: Modifier = Modifier, variant: TacticalVariant = TacticalVariant.Primary, enabled: Boolean = true, loading: Boolean = false)`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/ui/theme/WardenColorsTest.kt`:

```kotlin
package com.workoutwarden.ui.theme

import androidx.compose.ui.graphics.Color
import com.workoutwarden.ui.components.TacticalVariant
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class WardenColorsTest {
    // Unit tests run with the module dir (kotlin/app) as working directory.
    private val themeTs = File("../../src/common/theme.ts")

    @Test
    fun `every theme_ts token exists with the same hex`() {
        // Sync guard while the RN app is the reference; skipped after the
        // Phase 6 cutover deletes src/.
        assumeTrue("RN theme.ts gone (post-cutover)", themeTs.exists())
        val tokens = Regex("""(\w+): '#([0-9A-Fa-f]{6})'""")
            .findAll(themeTs.readText())
            .associate { it.groupValues[1] to Color(0xFF000000 or it.groupValues[2].toLong(16)) }
        assertEquals(14, tokens.size)
        assertEquals(tokens.keys, WardenColors.byName.keys)
        tokens.forEach { (name, color) -> assertEquals(name, color, WardenColors.byName[name]) }
    }

    @Test
    fun `tactical variants match the RN button`() {
        assertEquals(WardenColors.primary, TacticalVariant.Primary.bg)
        assertEquals(WardenColors.ink, TacticalVariant.Dark.bg)
        assertEquals(WardenColors.secondary, TacticalVariant.Green.bg)
        assertEquals(Color.Transparent, TacticalVariant.Outline.bg)
        assertEquals(WardenColors.primary, TacticalVariant.Outline.fg)
        listOf(TacticalVariant.Primary, TacticalVariant.Dark, TacticalVariant.Green)
            .forEach { assertEquals(Color.White, it.fg) }
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.theme.*'`
Expected: compile error `Unresolved reference 'WardenColors'` / `'TacticalVariant'`.

- [ ] **Step 3: Implement the tokens**

`kotlin/app/src/main/java/com/workoutwarden/ui/theme/WardenColors.kt`:

```kotlin
package com.workoutwarden.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * App-wide colour tokens, ported 1:1 from src/common/theme.ts. The visual
 * language is "Tactical Logbook": dark surfaces, bright orange accents, sharp
 * corners, off-white paper. Use these instead of hex literals in composables.
 */
object WardenColors {
    val primary = Color(0xFFFF9800) // orange — active / progress / highlight
    val primaryDeep = Color(0xFFE68A00) // pressed-state orange
    val secondary = Color(0xFF4CAF50) // green — completion / success

    val ink = Color(0xFF111111) // dark surface backgrounds (cards, tab bar)
    val inkSoft = Color(0xFF1F1F22) // slightly raised dark surface
    val paper = Color(0xFFFFFFFF) // pure white inputs, modal sheets
    val cream = Color(0xFFFAFAF7) // off-white app background
    val rule = Color(0xFFE5E5E5) // hairline borders
    val muted = Color(0xFF666666) // secondary body text
    val faint = Color(0xFF999999) // tertiary text / placeholders
    val ghost = Color(0xFFBBBBBB) // placeholder text in inputs

    val warn = Color(0xFFF57C00)
    val warnBg = Color(0xFFFFF3E0)
    val hintAccent = Color(0xFFFFC080)

    val byName: Map<String, Color> = mapOf(
        "primary" to primary, "primaryDeep" to primaryDeep, "secondary" to secondary,
        "ink" to ink, "inkSoft" to inkSoft, "paper" to paper, "cream" to cream,
        "rule" to rule, "muted" to muted, "faint" to faint, "ghost" to ghost,
        "warn" to warn, "warnBg" to warnBg, "hintAccent" to hintAccent,
    )
}
```

`kotlin/app/src/main/java/com/workoutwarden/ui/theme/Theme.kt`:

```kotlin
package com.workoutwarden.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Square corners everywhere — Tactical Logbook has no rounded cards. */
val Square = RoundedCornerShape(0.dp)

private val WardenColorScheme = lightColorScheme(
    primary = WardenColors.primary,
    onPrimary = Color.White,
    secondary = WardenColors.secondary,
    onSecondary = Color.White,
    background = WardenColors.cream,
    onBackground = WardenColors.ink,
    surface = WardenColors.paper,
    onSurface = WardenColors.ink,
    outline = WardenColors.rule,
    error = WardenColors.warn,
)

@Composable
fun WardenTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WardenColorScheme,
        shapes = Shapes(
            extraSmall = Square, small = Square, medium = Square,
            large = Square, extraLarge = Square,
        ),
        content = content,
    )
}
```

`kotlin/app/src/main/java/com/workoutwarden/ui/components/TacticalButton.kt` (port of `src/components/TacticalButton.tsx`; the `icon` prop follows in Phase 3 together with the icon library):

```kotlin
package com.workoutwarden.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors

/** The one button style for the whole app: square corners, ALL-CAPS label.
 * Variants only differ in background/foreground. */
enum class TacticalVariant(val bg: Color, val fg: Color) {
    Primary(WardenColors.primary, Color.White),
    Dark(WardenColors.ink, Color.White),
    Green(WardenColors.secondary, Color.White),
    Outline(Color.Transparent, WardenColors.primary),
}

@Composable
fun TacticalButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: TacticalVariant = TacticalVariant.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val active = enabled && !loading
    val outline = if (variant == TacticalVariant.Outline) {
        Modifier.border(1.5.dp, WardenColors.primary)
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .alpha(
                when {
                    !active -> 0.45f
                    pressed -> 0.85f
                    else -> 1f
                },
            )
            .background(variant.bg)
            .then(outline)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = active,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = variant.fg,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
            )
        } else {
            Text(
                text = title.uppercase(),
                color = variant.fg,
                fontSize = 13.sp,
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.theme.*'`
Expected: `BUILD SUCCESSFUL`, `WardenColorsTest` 2 tests, 0 failures, **0 skipped** (theme.ts exists — check in `kotlin/app/build/test-results/testDebugUnitTest/TEST-com.workoutwarden.ui.theme.WardenColorsTest.xml`: `skipped="0"`).

Prove the test can fail: temporarily change `primary` to `0xFFFF9801`, run → FAIL `primary expected …`, then revert the change with Edit (not `git checkout`).

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/ui kotlin/app/src/test/java/com/workoutwarden/ui
git commit -m "feat(kotlin): Tactical theme tokens and TacticalButton

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Icon generator (WIDE crop) + launcher resources

**Files:**
- Create: `kotlin/art/splash-master.png` (copy of `assets/splash.png`), `kotlin/scripts/make-icons.py`, `kotlin/scripts/test_make_icons.py`, `kotlin/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`, `kotlin/app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`, `kotlin/app/src/main/res/values/ic_launcher_background.xml`
- Generated (committed): `kotlin/app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png`, `…/ic_launcher_round.png`, `…/ic_launcher_foreground.png`, `kotlin/app/src/main/res/drawable-nodpi/splash_icon.png`, `kotlin/app/src/main/res/drawable-nodpi/splash_full.png`
- Modify: `kotlin/app/src/main/AndroidManifest.xml` (icon attributes)

**Interfaces:**
- Produces: resources `@mipmap/ic_launcher`, `@mipmap/ic_launcher_round`, `@drawable/splash_icon` (553 px canvas, used by the system splash in Task 5), `@drawable/splash_full` (full image, used by `FullSplash` in Task 5); `make-icons.py` with `build_canvas(master: Image) -> Image` and `main(master_path: Path, res_dir: Path) -> None`.

Geometry (from the spec, approved in the visual companion; reference `docs/superpowers/specs/2026-10-03-kotlin-rewrite/icon-wide-reference.png`): the launcher shows the central 72 of 108 dp. That visible circle lies in the master (369 × 646) at center **(185, 315)**, diameter **369**. Canvas = `int(369 × 108 / 72)` = **553 px** square; area outside the image width = blurred cover-fit of the master (Gaussian radius 18).

- [ ] **Step 1: Copy the master**

```bash
mkdir -p kotlin/art kotlin/scripts
cp assets/splash.png kotlin/art/splash-master.png
python3 -c "from PIL import Image; print(Image.open('kotlin/art/splash-master.png').size)"
```

Expected: `(369, 646)`.

- [ ] **Step 2: Write the failing test**

`kotlin/scripts/test_make_icons.py`:

```python
"""Tests for make-icons.py. Run: python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'"""
import importlib.util
import tempfile
import unittest
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('make_icons', HERE / 'make-icons.py')
mi = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mi)
MASTER = HERE.parent / 'art' / 'splash-master.png'

LEGACY = {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96, 'xxhdpi': 144, 'xxxhdpi': 192}
ADAPTIVE = {'mdpi': 108, 'hdpi': 162, 'xhdpi': 216, 'xxhdpi': 324, 'xxxhdpi': 432}


class MakeIconsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.res = Path(cls.tmp.name)
        mi.main(MASTER, cls.res)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def test_canvas_is_553_and_centred_on_the_rider(self):
        master = Image.open(MASTER).convert('RGB')
        canvas = mi.build_canvas(master)
        self.assertEqual(canvas.size, (553, 553))
        # canvas centre = master (185, 315), pasted at integer offset (91, -38)
        self.assertEqual(canvas.getpixel((276, 276)), master.getpixel((185, 314)))

    def test_canvas_sides_are_filled_not_black(self):
        canvas = mi.build_canvas(Image.open(MASTER).convert('RGB'))
        # columns 0..90 lie left of the master; they must carry the blurred backdrop
        r, g, b = canvas.getpixel((10, 276))
        self.assertGreater(r + g + b, 60)

    def test_legacy_sizes(self):
        for density, px in LEGACY.items():
            for name in ('ic_launcher.png', 'ic_launcher_round.png'):
                im = Image.open(self.res / f'mipmap-{density}' / name)
                self.assertEqual(im.size, (px, px), f'{density}/{name}')

    def test_round_icon_has_transparent_corners(self):
        im = Image.open(self.res / 'mipmap-xxxhdpi' / 'ic_launcher_round.png').convert('RGBA')
        self.assertEqual(im.getpixel((0, 0))[3], 0)
        self.assertEqual(im.getpixel((96, 96))[3], 255)

    def test_adaptive_foreground_sizes_and_opaque(self):
        for density, px in ADAPTIVE.items():
            im = Image.open(self.res / f'mipmap-{density}' / 'ic_launcher_foreground.png')
            self.assertEqual(im.size, (px, px), density)
            self.assertEqual(im.mode, 'RGB', 'full-bleed foreground must be opaque')

    def test_splash_drawables(self):
        icon = Image.open(self.res / 'drawable-nodpi' / 'splash_icon.png')
        self.assertEqual(icon.size, (553, 553))
        full = Image.open(self.res / 'drawable-nodpi' / 'splash_full.png')
        self.assertEqual(full.size, (369, 646))


if __name__ == '__main__':
    unittest.main()
```

- [ ] **Step 3: Run the test to verify it fails**

Run: `python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'`
Expected: ERROR `FileNotFoundError: … make-icons.py`.

- [ ] **Step 4: Implement the script**

`kotlin/scripts/make-icons.py`:

```python
#!/usr/bin/env python3
"""Generates every launcher-icon and splash bitmap from kotlin/art/splash-master.png.

Icon = the WIDE crop approved on 2026-10-03 (spec: Icon and splash). Adaptive
launchers show only the central 72 of the 108 dp canvas, so the canvas is built
around the circle that should stay visible: centre (185, 315) in master pixels,
diameter 369 (the full image width, wings included). Where the canvas is wider
than the master, a blurred cover-fit of the master fills in, so square/squircle
masks never show a hard edge.

Usage: python3 kotlin/scripts/make-icons.py   (writes into kotlin/app/src/main/res)
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

VIS_CX, VIS_CY, VIS_D = 185, 315, 369
CANVAS = int(VIS_D * 108 / 72)  # 553
LEGACY = {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96, 'xxhdpi': 144, 'xxxhdpi': 192}
ADAPTIVE = {'mdpi': 108, 'hdpi': 162, 'xhdpi': 216, 'xxhdpi': 324, 'xxxhdpi': 432}

ROOT = Path(__file__).resolve().parent.parent


def build_canvas(master: Image.Image) -> Image.Image:
    w, h = master.size
    scale = max(CANVAS / w, CANVAS / h)
    backdrop = master.resize((round(w * scale), round(h * scale)), Image.LANCZOS)
    backdrop = backdrop.filter(ImageFilter.GaussianBlur(18))
    canvas = Image.new('RGB', (CANVAS, CANVAS))
    canvas.paste(backdrop, ((CANVAS - backdrop.width) // 2,
                            int(CANVAS / 2 - VIS_CY * backdrop.height / h)))
    canvas.paste(master, (int(CANVAS / 2 - VIS_CX), int(CANVAS / 2 - VIS_CY)))
    return canvas


def visible_square(canvas: Image.Image) -> Image.Image:
    """The central 72/108 of the canvas — what an adaptive launcher shows."""
    inner = round(CANVAS * 72 / 108)
    off = (CANVAS - inner) // 2
    return canvas.crop((off, off, off + inner, off + inner))


def round_mask(img: Image.Image) -> Image.Image:
    mask = Image.new('L', img.size, 0)
    ImageDraw.Draw(mask).ellipse((0, 0, img.width - 1, img.height - 1), fill=255)
    out = Image.new('RGBA', img.size, (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    return out


def main(master_path: Path, res_dir: Path) -> None:
    master = Image.open(master_path).convert('RGB')
    canvas = build_canvas(master)
    legacy = visible_square(canvas)
    for density, px in LEGACY.items():
        d = res_dir / f'mipmap-{density}'
        d.mkdir(parents=True, exist_ok=True)
        icon = legacy.resize((px, px), Image.LANCZOS)
        icon.save(d / 'ic_launcher.png')
        round_mask(icon).save(d / 'ic_launcher_round.png')
    for density, px in ADAPTIVE.items():
        d = res_dir / f'mipmap-{density}'
        canvas.resize((px, px), Image.LANCZOS).save(d / 'ic_launcher_foreground.png')
    nodpi = res_dir / 'drawable-nodpi'
    nodpi.mkdir(parents=True, exist_ok=True)
    # System splash masks its icon to the central 2/3 circle — same ratio as
    # the launcher, so the splash icon is exactly the launcher icon.
    canvas.save(nodpi / 'splash_icon.png')
    master.save(nodpi / 'splash_full.png')


if __name__ == '__main__':
    main(ROOT / 'art' / 'splash-master.png', ROOT / 'app' / 'src' / 'main' / 'res')
```

- [ ] **Step 5: Run the test to verify it passes**

Run: `python3 -m unittest discover -s kotlin/scripts -p 'test_*.py' -v`
Expected: 6 tests `ok`. If `test_canvas_is_553_and_centred_on_the_rider` fails by a pixel row: the paste offset is `int(276.5 - 315) = int(-38.5) = -38`, so canvas y=276 = master y=314 — adjust the test, not the geometry.

- [ ] **Step 6: Generate the resources and write the adaptive XMLs**

```bash
python3 kotlin/scripts/make-icons.py
ls kotlin/app/src/main/res/mipmap-xxxhdpi kotlin/app/src/main/res/drawable-nodpi
```

Expected: `ic_launcher.png ic_launcher_foreground.png ic_launcher_round.png` and `splash_full.png splash_icon.png`.

`kotlin/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` (identical content in `ic_launcher_round.xml`):

```xml
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
</adaptive-icon>
```

`kotlin/app/src/main/res/values/ic_launcher_background.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- ink; fully covered by the opaque full-bleed foreground -->
    <color name="ic_launcher_background">#111111</color>
</resources>
```

In `kotlin/app/src/main/AndroidManifest.xml` add to the `<application>` tag:

```xml
        android:icon="@mipmap/ic_launcher"
        android:roundIcon="@mipmap/ic_launcher_round"
```

- [ ] **Step 7: Visual check + build**

Look at `kotlin/app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png` with the Read tool (image): it must match `docs/superpowers/specs/2026-10-03-kotlin-rewrite/icon-wide-reference.png` (rider + bear + wings in the circle).

Run: `kotlin/gradlew -p kotlin :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 8: Commit**

```bash
git add kotlin/art kotlin/scripts kotlin/app/src/main/res kotlin/app/src/main/AndroidManifest.xml
git commit -m "feat(kotlin): launcher icon and splash bitmaps from the splash image (WIDE crop)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Startup gate (AppContainer + StartupViewModel)

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/AppContainer.kt`, `kotlin/app/src/main/java/com/workoutwarden/WardenApplication.kt`, `kotlin/app/src/main/java/com/workoutwarden/startup/StartupViewModel.kt`
- Modify: `kotlin/app/src/main/AndroidManifest.xml` (`android:name=".WardenApplication"`)
- Test: `kotlin/app/src/test/java/com/workoutwarden/startup/StartupViewModelTest.kt`

**Interfaces:**
- Consumes: —
- Produces: `class AppContainer { suspend fun initialize() }`; `class WardenApplication : Application { val container: AppContainer }`; `sealed interface StartupState { data object Loading; data object Ready; data class Failed(val message: String) }`; `class StartupViewModel(initialize: suspend () -> Unit) : ViewModel { val state: StateFlow<StartupState>; fun retry() }`; `StartupViewModel.factory(initialize: suspend () -> Unit): ViewModelProvider.Factory`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/startup/StartupViewModelTest.kt`:

```kotlin
package com.workoutwarden.startup

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StartupViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `stays loading until init completes, then ready`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val vm = StartupViewModel { gate.await() }
        advanceUntilIdle()
        assertEquals(StartupState.Loading, vm.state.value)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(StartupState.Ready, vm.state.value)
    }

    @Test
    fun `init failure becomes Failed with the message`() = runTest(dispatcher) {
        val vm = StartupViewModel { error("disk full") }
        advanceUntilIdle()
        assertEquals(StartupState.Failed("disk full"), vm.state.value)
    }

    @Test
    fun `exception without message falls back to the class name`() = runTest(dispatcher) {
        val vm = StartupViewModel { throw IllegalStateException() }
        advanceUntilIdle()
        assertEquals(StartupState.Failed("IllegalStateException"), vm.state.value)
    }

    @Test
    fun `retry after failure runs init again`() = runTest(dispatcher) {
        var calls = 0
        val vm = StartupViewModel {
            calls++
            if (calls == 1) error("disk full")
        }
        advanceUntilIdle()
        vm.retry()
        advanceUntilIdle()
        assertEquals(StartupState.Ready, vm.state.value)
        assertEquals(2, calls)
    }

    @Test
    fun `retry while loading or ready is ignored`() = runTest(dispatcher) {
        // Phase 1 puts seedDB behind this gate: two concurrent runs must never happen.
        var calls = 0
        val gate = CompletableDeferred<Unit>()
        val vm = StartupViewModel {
            calls++
            gate.await()
        }
        advanceUntilIdle()
        vm.retry()
        advanceUntilIdle()
        assertEquals(1, calls)
        gate.complete(Unit)
        advanceUntilIdle()
        vm.retry()
        advanceUntilIdle()
        assertEquals(1, calls)
        assertEquals(StartupState.Ready, vm.state.value)
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.startup.*'`
Expected: compile error `Unresolved reference 'StartupViewModel'`.

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/startup/StartupViewModel.kt`:

```kotlin
package com.workoutwarden.startup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface StartupState {
    data object Loading : StartupState
    data object Ready : StartupState
    data class Failed(val message: String) : StartupState
}

/**
 * Runs the startup gate once and exposes it as state. The system splash stays
 * up while [StartupState.Loading]; a failure shows an error screen with retry
 * instead of a splash that never goes away.
 */
class StartupViewModel(private val initialize: suspend () -> Unit) : ViewModel() {
    private val _state = MutableStateFlow<StartupState>(StartupState.Loading)
    val state: StateFlow<StartupState> = _state.asStateFlow()

    init {
        run()
    }

    /** Only from [StartupState.Failed] — never two initializations at once. */
    fun retry() {
        if (_state.value is StartupState.Failed) run()
    }

    private fun run() {
        _state.value = StartupState.Loading
        viewModelScope.launch {
            _state.value = try {
                initialize()
                StartupState.Ready
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                StartupState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    companion object {
        fun factory(initialize: suspend () -> Unit): ViewModelProvider.Factory =
            viewModelFactory { initializer { StartupViewModel(initialize) } }
    }
}
```

`kotlin/app/src/main/java/com/workoutwarden/AppContainer.kt`:

```kotlin
package com.workoutwarden

/**
 * App-wide singletons. [initialize] is the startup gate: the only thing allowed
 * to hold the splash screen. Phase 1 puts initDB() here; never add network
 * calls — the app must start fully offline.
 */
class AppContainer {
    suspend fun initialize() = Unit
}
```

`kotlin/app/src/main/java/com/workoutwarden/WardenApplication.kt`:

```kotlin
package com.workoutwarden

import android.app.Application

class WardenApplication : Application() {
    val container: AppContainer by lazy { AppContainer() }
}
```

Manifest: in the `<application>` tag add `android:name=".WardenApplication"`.

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.startup.*'`
Expected: `BUILD SUCCESSFUL`, 5 tests, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/AppContainer.kt kotlin/app/src/main/java/com/workoutwarden/WardenApplication.kt kotlin/app/src/main/java/com/workoutwarden/startup kotlin/app/src/test/java/com/workoutwarden/startup kotlin/app/src/main/AndroidManifest.xml
git commit -m "feat(kotlin): startup gate with Loading/Ready/Failed and guarded retry

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: System splash, Compose splash, error screen, placeholder home

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/splash/SplashSequence.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/splash/FullSplash.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/startup/StartupErrorScreen.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/home/PlaceholderHome.kt`, `kotlin/app/src/main/res/values/colors.xml`, `kotlin/app/src/main/res/values/themes.xml`
- Modify: `kotlin/app/src/main/java/com/workoutwarden/MainActivity.kt` (full rewrite), `kotlin/app/src/main/AndroidManifest.xml` (theme, `configChanges`)
- Test: `kotlin/app/src/test/java/com/workoutwarden/ui/splash/SplashSequenceTest.kt`

**Interfaces:**
- Consumes: `WardenColors`, `WardenTheme`, `TacticalButton` (Task 2); `@drawable/splash_icon`, `@drawable/splash_full` (Task 3); `StartupViewModel`, `StartupState`, `WardenApplication.container` (Task 4).
- Produces: `object SplashTiming { FADE_IN_MS: Int = 750; HOLD_MS: Long = 750; FADE_OUT_MS: Int = 750 }`; `suspend fun runSplashSequence(fadeInImage: suspend (durationMs: Int) -> Unit, fadeOutSplash: suspend (durationMs: Int) -> Unit)`; `@Composable fun FullSplash(onFinished: () -> Unit)`; `@Composable fun StartupErrorScreen(message: String, onRetry: () -> Unit)`; `@Composable fun StartupLoadingScreen()`; `@Composable fun PlaceholderHome()`.

- [ ] **Step 1: Write the failing test**

`kotlin/app/src/test/java/com/workoutwarden/ui/splash/SplashSequenceTest.kt`:

```kotlin
package com.workoutwarden.ui.splash

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SplashSequenceTest {
    @Test
    fun `image fades in, holds, then the whole splash fades out`() = runTest {
        val events = mutableListOf<String>()
        runSplashSequence(
            fadeInImage = { ms ->
                events += "in:$ms@$currentTime"
                delay(ms.toLong())
            },
            fadeOutSplash = { ms ->
                events += "out:$ms@$currentTime"
                delay(ms.toLong())
            },
        )
        // Same choreography as Splash.tsx: 750 fade-in, 750 minimum hold, 750 fade-out.
        assertEquals(listOf("in:750@0", "out:750@1500"), events)
        assertEquals(2250L, currentTime)
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.splash.*'`
Expected: compile error `Unresolved reference 'runSplashSequence'`.

- [ ] **Step 3: Implement the sequence**

`kotlin/app/src/main/java/com/workoutwarden/ui/splash/SplashSequence.kt`:

```kotlin
package com.workoutwarden.ui.splash

import kotlinx.coroutines.delay

object SplashTiming {
    const val FADE_IN_MS = 750
    const val HOLD_MS = 750L
    const val FADE_OUT_MS = 750
}

/**
 * Choreography of the full-screen splash, ported from Splash.tsx: the image
 * fades in, stays at least [SplashTiming.HOLD_MS], then the whole splash fades
 * out over the app. Kept free of Compose so the timing is unit-testable; the
 * system splash has already waited for the startup gate when this runs.
 */
suspend fun runSplashSequence(
    fadeInImage: suspend (durationMs: Int) -> Unit,
    fadeOutSplash: suspend (durationMs: Int) -> Unit,
) {
    fadeInImage(SplashTiming.FADE_IN_MS)
    delay(SplashTiming.HOLD_MS)
    fadeOutSplash(SplashTiming.FADE_OUT_MS)
}
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.ui.splash.*'`
Expected: `BUILD SUCCESSFUL`, 1 test, 0 failures.

- [ ] **Step 5: Composables**

`kotlin/app/src/main/java/com/workoutwarden/ui/splash/FullSplash.kt`:

```kotlin
package com.workoutwarden.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.ui.theme.WardenColors

/** Full-screen splash image + title, drawn on top of the app and faded out over it. */
@Composable
fun FullSplash(onFinished: () -> Unit) {
    val imageAlpha = remember { Animatable(0f) }
    val splashAlpha = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        runSplashSequence(
            fadeInImage = { ms -> imageAlpha.animateTo(1f, tween(ms, easing = LinearEasing)) },
            fadeOutSplash = { ms -> splashAlpha.animateTo(0f, tween(ms, easing = LinearEasing)) },
        )
        onFinished()
    }
    // ink underneath = seamless hand-over from the ink system splash
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = splashAlpha.value }
            .background(WardenColors.ink),
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = imageAlpha.value }) {
            Image(
                painter = painterResource(R.drawable.splash_full),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Column(
                modifier = Modifier.align(Alignment.Center).offset(y = 60.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "WORKOUT WARDEN",
                    color = WardenColors.primary,
                    fontSize = 34.sp,
                    lineHeight = 34.sp,
                    letterSpacing = 4.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "STRENGTH JOURNAL",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    letterSpacing = 6.sp,
                )
            }
        }
    }
}
```

`kotlin/app/src/main/java/com/workoutwarden/ui/startup/StartupErrorScreen.kt`:

```kotlin
package com.workoutwarden.ui.startup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.theme.WardenColors

/** Shown instead of a splash that never goes away when the startup gate fails. */
@Composable
fun StartupErrorScreen(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WardenColors.ink)
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, alignment = Alignment.CenterVertically),
    ) {
        Text(
            text = "STARTUP FAILED",
            color = WardenColors.primary,
            fontSize = 13.sp,
            letterSpacing = 2.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(text = message, color = Color.White, fontSize = 15.sp)
        TacticalButton(
            title = "Retry",
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Startup gate running. Hidden behind the system splash on the first start;
 * only visible while a retry is in progress. */
@Composable
fun StartupLoadingScreen() {
    Box(
        modifier = Modifier.fillMaxSize().background(WardenColors.ink),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = WardenColors.primary)
    }
}
```

`kotlin/app/src/main/java/com/workoutwarden/ui/home/PlaceholderHome.kt`:

```kotlin
package com.workoutwarden.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.BuildConfig
import com.workoutwarden.ui.theme.WardenColors

/** Stand-in until Phase 3 builds the real Home screen. */
@Composable
fun PlaceholderHome() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WardenColors.cream)
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "WORKOUT WARDEN",
            color = WardenColors.ink,
            fontSize = 22.sp,
            letterSpacing = 2.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "KOTLIN · PHASE 0 · ${BuildConfig.VERSION_NAME}",
            color = WardenColors.muted,
            fontSize = 11.sp,
            letterSpacing = 1.6.sp,
        )
    }
}
```

- [ ] **Step 6: Themes, colors, manifest**

`kotlin/app/src/main/res/values/colors.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="ink">#111111</color>
</resources>
```

`kotlin/app/src/main/res/values/themes.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.Warden" parent="android:Theme.Material.Light.NoActionBar">
        <item name="android:windowBackground">@color/ink</item>
    </style>

    <!-- System splash: the launcher icon on ink, held by setKeepOnScreenCondition
         until the startup gate is done. splash_icon is the same 553 px canvas as
         the adaptive foreground, so the splash shows exactly the launcher icon. -->
    <style name="Theme.Warden.Starting" parent="Theme.SplashScreen">
        <item name="windowSplashScreenBackground">@color/ink</item>
        <item name="windowSplashScreenAnimatedIcon">@drawable/splash_icon</item>
        <item name="postSplashScreenTheme">@style/Theme.Warden</item>
    </style>
</resources>
```

In `kotlin/app/src/main/AndroidManifest.xml`: `<application android:theme="@style/Theme.Warden.Starting" …>` and on `<activity>` (like the RN app — no activity recreation on rotation/dark mode, so the splash doesn't replay):

```xml
            android:configChanges="keyboard|keyboardHidden|orientation|screenLayout|screenSize|smallestScreenSize|uiMode"
```

- [ ] **Step 7: Wire up MainActivity**

`kotlin/app/src/main/java/com/workoutwarden/MainActivity.kt` (full replacement):

```kotlin
package com.workoutwarden

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workoutwarden.startup.StartupState
import com.workoutwarden.startup.StartupViewModel
import com.workoutwarden.ui.home.PlaceholderHome
import com.workoutwarden.ui.splash.FullSplash
import com.workoutwarden.ui.startup.StartupErrorScreen
import com.workoutwarden.ui.startup.StartupLoadingScreen
import com.workoutwarden.ui.theme.WardenTheme

class MainActivity : ComponentActivity() {
    private val startup: StartupViewModel by viewModels {
        StartupViewModel.factory((application as WardenApplication).container::initialize)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Only the first Loading holds the system splash; once it is gone, a
        // retry shows StartupLoadingScreen instead.
        splash.setKeepOnScreenCondition { startup.state.value == StartupState.Loading }

        setContent {
            WardenTheme {
                val state by startup.state.collectAsStateWithLifecycle()
                var splashDone by rememberSaveable { mutableStateOf(false) }
                when (val s = state) {
                    StartupState.Loading -> StartupLoadingScreen()
                    is StartupState.Failed -> StartupErrorScreen(s.message, onRetry = startup::retry)
                    StartupState.Ready -> Box(Modifier.fillMaxSize()) {
                        PlaceholderHome()
                        if (!splashDone) FullSplash(onFinished = { splashDone = true })
                    }
                }
            }
        }
    }
}
```

- [ ] **Step 8: Run all tests + build**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`; tests: BuildSmokeTest 2, WardenColorsTest 2, StartupViewModelTest 5, SplashSequenceTest 1 — 10 total, 0 failures.

- [ ] **Step 9: Commit**

```bash
git add kotlin/app/src/main kotlin/app/src/test
git commit -m "feat(kotlin): system splash held by the startup gate, full-screen splash, error screen

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: Device smoke test + CLAUDE.md

**Files:**
- Modify: `CLAUDE.md` (new section "Kotlin rewrite (in progress)")

**Interfaces:**
- Consumes: debug APK from Task 5 (`kotlin/app/build/outputs/apk/debug/app-debug.apk`), release APK from Task 1 (signature check only).

- [ ] **Step 1: Install the debug APK next to the RN app**

Phone unlocked and connected via USB:

```bash
ADB=~/Android/Sdk/platform-tools/adb
$ADB -s 34061FDH2005AW install -r kotlin/app/build/outputs/apk/debug/app-debug.apk
$ADB -s 34061FDH2005AW shell dumpsys package com.workoutwarden.kt | grep -E "versionName|lastUpdateTime" </dev/null
$ADB -s 34061FDH2005AW shell dumpsys package com.workoutwarden | grep -E "versionName" </dev/null
```

Expected: `com.workoutwarden.kt` → `versionName=3.0.0-dev.1`; `com.workoutwarden` → still `versionName=2.2.19` (RN app untouched). If `dumpsys` returns nothing: `adb kill-server && adb start-server`, then check again (see CLAUDE.md "Sideloading").

- [ ] **Step 2: Signature of the installed RN app = Kotlin release key**

```bash
P=$($ADB -s 34061FDH2005AW shell pm path com.workoutwarden </dev/null | sed 's/package://' | tr -d '\r' | head -1)
$ADB -s 34061FDH2005AW pull "$P" /tmp/claude-1000/-home-pascal-Code-workout-warden/rn-base.apk
~/Android/Sdk/build-tools/36.0.0/apksigner verify --print-certs /tmp/claude-1000/-home-pascal-Code-workout-warden/rn-base.apk | grep SHA-256
```

Expected: `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c` — identical to Task 1, Step 7. If it differs, the Phase 6 cutover plan is invalid → stop and report to the user.

- [ ] **Step 3: Manual smoke test (the user looks at it on the phone)**

Checklist, to be confirmed by the user:
1. The home screen shows "Warden KT" with the new icon (rider + bear + wings in the circle), next to the old "Workout Warden" icon.
2. Launch: ink system splash with the same icon → full-screen image fades in with "WORKOUT WARDEN / STRENGTH JOURNAL" → fades out to the placeholder screen "KOTLIN · PHASE 0 · 3.0.0-dev.1".
3. Rotate the phone / toggle dark mode on the placeholder screen: **no** splash replay.
4. Back out and start again: splash runs again (that's correct — new start).

- [ ] **Step 4: CLAUDE.md section**

Insert into `CLAUDE.md` after the "Commands" section:

```markdown
## Kotlin rewrite (in progress)

Native Compose rewrite in `kotlin/` (spec `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md`, one plan per phase in `docs/superpowers/plans/2026-10-03-kotlin-phase*`). The RN app stays the production app until the Phase 6 cutover.

- Build/test from the repo root: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:assembleDebug`. AGP 9 compiles Kotlin itself — never add the `org.jetbrains.kotlin.android` plugin or `kotlinOptions {}`. `compileSdk 37` (required by current AndroidX), `targetSdk 36`.
- Debug build = `com.workoutwarden.kt` ("Warden KT"), lives next to the RN app. **Never install the Kotlin release APK before Phase 6** — it is `com.workoutwarden` and replaces the RN app including its data.
- Signing: `kotlin/app/debug.keystore` = copy of `android/app/debug.keystore` (cert SHA-256 `fac61745…91033b9c`); the cutover only works with this key.
- Icon/splash bitmaps are generated: `python3 kotlin/scripts/make-icons.py` from `kotlin/art/splash-master.png` (test: `python3 -m unittest discover -s kotlin/scripts -p 'test_*.py'`). Don't edit the PNGs in `res/` by hand.
- `AppContainer.initialize()` is the only startup gate — no network calls on that path (offline rule above applies unchanged).
```

- [ ] **Step 5: Commit**

```bash
git add CLAUDE.md
git commit -m "docs(claude-md): Kotlin rewrite section (Phase 0)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
git log -1 --format=%B | grep 'Co-Authored-By'
```

Expected: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
