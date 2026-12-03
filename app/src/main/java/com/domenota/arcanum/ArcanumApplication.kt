package com.domenota.arcanum

import android.app.Application
import com.domenota.arcanum.database.CatalogDatabase

class ArcanumApplication : Application() {
    val catalog: CatalogDatabase by lazy { CatalogDatabase.open(this) }
}
