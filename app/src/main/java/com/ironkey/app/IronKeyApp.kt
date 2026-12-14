package com.ironkey.app

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.ironkey.app.data.VaultSessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class IronKeyApp : Application() {

    lateinit var session: VaultSessionManager
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        System.loadLibrary("sqlcipher")
        session = VaultSessionManager(this)

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                session.onAppBackgrounded()
            }

            override fun onStart(owner: LifecycleOwner) {
                appScope.launch {
                    session.onAppForegrounded()
                }
            }
        })
    }
}
