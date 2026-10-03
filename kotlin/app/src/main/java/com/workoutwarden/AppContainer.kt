package com.workoutwarden

/**
 * App-wide singletons. [initialize] is the startup gate: the only thing allowed
 * to hold the splash screen. Phase 1 puts initDB() here; never add network
 * calls — the app must start fully offline.
 */
class AppContainer {
    suspend fun initialize() = Unit
}
