package com.liangji.bodymeasure

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.liangji.bodymeasure.domain.sync.SyncDirection
import com.liangji.bodymeasure.domain.sync.SyncEngine
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class BodyMeasureApplication : Application(), DefaultLifecycleObserver {
    @Inject
    lateinit var syncEngine: SyncEngine

    override fun onCreate() {
        super<Application>.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        syncEngine.autoSync(SyncDirection.PULL)
    }

    override fun onStop(owner: LifecycleOwner) {
        syncEngine.autoSync(SyncDirection.PUSH)
    }
}
