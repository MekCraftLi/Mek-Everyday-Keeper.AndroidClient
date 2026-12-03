package com.mekcraft.everydaykeeper

import android.app.Application
import com.mekcraft.everydaykeeper.data.local.KeeperDatabase
import com.mekcraft.everydaykeeper.worker.SyncWorker

class KeeperApp : Application() {
    val database: KeeperDatabase by lazy { KeeperDatabase.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        SyncWorker.schedulePeriodic(this)
    }
}
