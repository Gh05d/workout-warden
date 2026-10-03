package com.workoutwarden

import android.app.Application
import com.workoutwarden.data.WardenDb

class WardenApplication : Application() {
    val container: AppContainer by lazy {
        AppContainer(dbProvider = { WardenDb(this).writableDatabase })
    }
}
