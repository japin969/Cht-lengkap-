package com.jayra.app

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.jayra.app.data.NetworkClient
import com.jayra.app.di.AppModule
import com.jayra.app.util.ErrorHandler
import timber.log.Timber

class JayraApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        com.jayra.app.util.GlassEffectPrefs.init(this)
        instance = this
        runCatching { Coil.setImageLoader(this) }

        initTimber()
        runCatching {
            com.google.android.gms.security.ProviderInstaller.installIfNeededAsync(
                this,
                object : com.google.android.gms.security.ProviderInstaller.ProviderInstallListener {
                    override fun onProviderInstalled() {}
                    override fun onProviderInstallFailed(errorCode: Int, recoveryIntent: android.content.Intent?) {}
                }
            )
        }

        // Eksplisit inisialisasi Firebase sebelum modul lain mengaksesnya
        try {
            FirebaseApp.initializeApp(this)
            FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(true)
        } catch (e: Exception) {
            Timber.e(e, "FirebaseApp.initializeApp gagal")
        }

        runCatching {
            AppModule.init(applicationContext)
        }.onFailure { error ->
            Timber.w(error, "AppModule.init gagal pada startup awal")
        }

        // Create notification channel for media playback
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                "media_playback",
                "Media Playback",
                android.app.NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notification channel for music playback controls"
                setSound(null, null)
                enableVibration(false)
            }
            val manager = getSystemService(android.app.NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        // Presence heartbeat tied to process foreground/background.
        runCatching {
            androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(
                object : androidx.lifecycle.DefaultLifecycleObserver {
                    override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                        com.jayra.app.security.PresenceManager.onForeground(
                            applicationContext,
                            com.jayra.app.di.AppModule.firestore
                        )
                    }

                    override fun onStop(owner: androidx.lifecycle.LifecycleOwner) {
                        com.jayra.app.security.PresenceManager.onBackground()
                    }
                }
            )
        }

        if (!isRunningUnitTest()) {
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler(
                ErrorHandler(
                    appContext = applicationContext,
                    previousHandler = previousHandler
                )
            )
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient(NetworkClient.okHttpClient)
            .crossfade(true)
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            // Cache dibersihkan oleh Coil
        }
    }

    private fun initTimber() {
        if (Timber.forest().isNotEmpty()) return
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        } else {
            Timber.plant(ReleaseCrashLogTree())
        }
    }

    private fun isRunningUnitTest(): Boolean {
        return "robolectric".equals(Build.FINGERPRINT, ignoreCase = true)
    }

    private class ReleaseCrashLogTree : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            if (priority >= Log.ERROR) {
                Log.e(tag ?: "JayraRelease", message, t)
            }
        }
    }

    companion object {
        @Volatile
        private var instance: JayraApp? = null

        fun appContextOrNull(): Context? = instance?.applicationContext
    }
}
