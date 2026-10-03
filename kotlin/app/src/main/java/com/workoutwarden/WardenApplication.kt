package com.workoutwarden

import android.app.Application

class WardenApplication : Application() {
    val container: AppContainer by lazy { AppContainer() }
}
