package com.shesafe.app

import android.app.Application
import com.google.firebase.FirebaseApp

class SheSafeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (FirebaseApp.getApps(this).isNotEmpty()) AppCheckInstaller.install()
    }
}
