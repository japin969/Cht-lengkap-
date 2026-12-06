package com.jayra.app.di

import android.content.Context
import com.jayra.app.R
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
import com.jayra.app.security.SignalE2eeManager
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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
    private var signalE2eeManagerInstance: SignalE2eeManager? = null

    private val securityScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var authListenerRegistered = false

    fun init(context: Context) {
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
                    appDatabase = AppDatabase.getDatabase(context.applicationContext)
                }
            }
        }

        val signalManager = provideSignalE2eeManager(context.applicationContext)
        if (!authListenerRegistered) {
            synchronized(this) {
                if (!authListenerRegistered) {
                    runCatching {
                        FirebaseAuth.getInstance().addAuthStateListener { firebaseAuth ->
                            val uid = firebaseAuth.currentUser?.uid ?: return@addAuthStateListener
                            securityScope.launch {
                                runCatching { signalManager.publishOwnDevice(uid) }
                            }
                        }
                    }.onSuccess {
                        authListenerRegistered = true
                    }
                }
            }
        }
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

    val database: AppDatabase
        get() = appDatabase ?: throw IllegalStateException("AppDatabase not initialized. Call AppModule.init(context) first.")

    fun provideAuthRepository(context: Context): AuthRepository {
        val dbId = context.applicationContext.getString(R.string.firestore_database_id)
        return AuthRepository(FirebaseFirestore.getInstance(dbId))
    }

    fun provideSignalE2eeManager(context: Context): SignalE2eeManager {
        val current = signalE2eeManagerInstance
        if (current != null) return current
        synchronized(this) {
            val existing = signalE2eeManagerInstance
            if (existing != null) return existing
            val db = provideFirestore(context)
                ?: throw IllegalStateException("Firestore belum tersedia untuk pertukaran kunci E2EE.")
            return SignalE2eeManager(context.applicationContext, db).also {
                signalE2eeManagerInstance = it
            }
        }
    }

    val signalE2eeManager: SignalE2eeManager?
        get() = signalE2eeManagerInstance

    val chatRepository: ChatRepository by lazy {
        ChatRepository(
            database.chatDao(),
            database.messageDao(),
            signalE2eeManager = signalE2eeManager
        )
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
