package com.domenota.arcanum

import android.app.Application
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.security.AccessManager
import com.domenota.arcanum.security.SetupStore

class ArcanumApplication : Application() {
    // All entry controllers observe one process-local access session. These do
    // not initialize Room or read media before the access gate.
    internal val accessManager: AccessManager by lazy { AccessManager(this) }
    internal val setupStore: SetupStore by lazy { SetupStore(this) }
    val catalog: CatalogDatabase by lazy { CatalogDatabase.open(this) }
}
