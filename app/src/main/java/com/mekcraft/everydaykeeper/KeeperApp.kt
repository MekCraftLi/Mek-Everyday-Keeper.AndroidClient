package com.mekcraft.everydaykeeper

import android.app.Application
import com.mekcraft.everydaykeeper.data.local.KeeperDatabase

class KeeperApp : Application() {
    val database: KeeperDatabase by lazy { KeeperDatabase.getInstance(this) }
}
