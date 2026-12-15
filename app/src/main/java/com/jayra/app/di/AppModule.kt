package com.jayra.app.di

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.jayra.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.jayra.app.data.AuthRepository
import com.jayra.app.data.CallRepository
import com.jayra.app.data.ChannelRepository
import com.jayra.app.data.ChatRepository
import com.jayra.app.data.CommunityRepository
import com.jayra.app.data.ContactNoteRepository
import com.jayra.app.data.ContactRepository
import com.jayra.app.data.GroupRepository
import com.jayra.app.data.local.AppDatabase
import com.jayra.app.data.StoryRepository
import com.jayra.app.data.UserRepository
import com.jayra.app.security.EncryptionHelper
import com.jayra.app.security.SecurityRepository
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Clean dependency provider providing singletons for repositories and security components.
 * Resolves the named Enterprise Firestore database ID from firebase_applet_config.xml.
 */
object AppModule {
    @Volatile
    private var databaseId: String? = null

    @Volatile
    private var appDatabase: AppDatabase? = null

    @Volatile
    private var appContext: Context? = null

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var networkRetryRegistered = false

    /**
     * Drains the offline send queue whenever connectivity returns. Registered
     * once from [init]; also kicked once at startup for messages queued by a
     * previous process that died while offline.
     */
    private fun registerNetworkRetry(context: Context) {
        if (networkRetryRegistered) return
        networkRetryRegistered = true
        runCatching {
            val cm = context.applicationContext
                .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    appScope.launch {
                        runCatching { chatRepository.retryPendingMessages() }
                    }
                }
            })
        }
        appScope.launch {
            runCatching { chatRepository.retryPendingMessages() }
        }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        // Seed the reactive active-account state used by ViewModels.
        runCatching {
            com.jayra.app.security.AccountSessionManager.getActiveUid(context.applicationContext)
        }
        if (databaseId == null) {
            synchronized(this) {
                if (databaseId == null) {
                    databaseId = context.applicationContext.getString(R.string.firestore_database_id)
                }
            }
        }
        if (appDatabase == null) {
            synchronized(this) {
                if (appDatabase == null) {
                    appDatabase = database
                }
            }
        }
        registerNetworkRetry(context.applicationContext)
    }

    /** Uid whose Room database is currently active (saved active account, else Firebase user). */
    fun activeDatabaseUid(context: Context): String {
        val switching = com.jayra.app.security.AccountSessionManager.isSwitching.value
        val firebaseUid = if (!switching) {
            runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid }
                .getOrNull()?.takeIf { it.isNotBlank() }
        } else null
        if (firebaseUid != null) return firebaseUid
        val saved = runCatching {
            com.jayra.app.security.AccountSessionManager.getActiveUid(context.applicationContext)
        }.getOrNull()
        return saved?.takeIf { it.isNotBlank() } ?: "guest"
    }

    fun provideFirestore(context: Context): FirebaseFirestore? {
        val dbId = context.applicationContext.getString(R.string.firestore_database_id)
        databaseId = dbId
        return try {
            FirebaseFirestore.getInstance(dbId)
        } catch (_: Exception) {
            null
        }
    }

    val firestore: FirebaseFirestore?
        get() {
            val dbId = databaseId ?: return null
            return try {
                FirebaseFirestore.getInstance(dbId)
            } catch (_: Exception) {
                null
            }
        }

    /**
     * Database of the currently active account, resolved on every access so
     * repositories transparently follow account switches. Each account has its
     * own Room file; switching NEVER wipes another account's data.
     */
    val database: AppDatabase
        get() {
            val ctx = appContext
                ?: appDatabase?.let { return it }
                ?: throw IllegalStateException("AppDatabase not initialized. Call AppModule.init(context) first.")
            val db = AppDatabase.getDatabaseForUser(ctx, activeDatabaseUid(ctx))
            appDatabase = db
            return db
        }

    fun switchDatabaseForUser(context: Context, uid: String) {
        synchronized(this) {
            // Point the active database at [uid]'s own file. No clearAllTables:
            // the previous account's database stays intact on disk for when the
            // user switches back.
            appDatabase = AppDatabase.getDatabaseForUser(context.applicationContext, uid)
        }
    }

    fun provideAuthRepository(context: Context): AuthRepository {
        val dbId = context.applicationContext.getString(R.string.firestore_database_id)
        return AuthRepository(FirebaseFirestore.getInstance(dbId))
    }

    val chatRepository: ChatRepository by lazy {
        ChatRepository(databaseProvider = { database })
    }

    val contactRepository: ContactRepository by lazy {
        ContactRepository()
    }

    val contactNoteRepository: ContactNoteRepository by lazy {
        ContactNoteRepository()
    }

    val groupRepository: GroupRepository by lazy {
        GroupRepository()
    }

    val channelRepository: ChannelRepository by lazy {
        ChannelRepository()
    }

    val userRepository: UserRepository by lazy {
        UserRepository()
    }

    val callRepository: CallRepository by lazy {
        CallRepository()
    }

    val communityRepository: CommunityRepository by lazy {
        CommunityRepository()
    }

    val storyRepository: StoryRepository by lazy {
        StoryRepository()
    }

    val securityRepository: SecurityRepository
        get() = SecurityRepository

    val encryptionHelper: EncryptionHelper
        get() = EncryptionHelper
}
