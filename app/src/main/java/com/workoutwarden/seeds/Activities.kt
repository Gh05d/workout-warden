package com.workoutwarden.seeds

/** Free-form activity catalogue. Upserted by slug on every start: grows, never
 * shrinks, no SEED_REVISION interplay. List order = id order on a fresh install;
 * an upgraded device appends new entries after its existing ids. Names share legend
 * space with plan names — keep them distinct ("Surfing", not "Surf"). */
val ACTIVITIES: List<ActivitySeed> = listOf(
    ActivitySeed("surf", "Surfing"),
    ActivitySeed("altinha", "Altinha"),
    ActivitySeed("run", "Running"),
    ActivitySeed("climb", "Climbing"),
    ActivitySeed("snowboard", "Snowboarding"),
)
