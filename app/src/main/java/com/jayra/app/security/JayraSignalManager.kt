package com.jayra.app.security

import android.content.Context
import android.util.Base64
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.jayra.app.JayraApp
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.UntrustedIdentityException
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.kem.KEMPublicKey
import org.signal.libsignal.protocol.message.CiphertextMessage
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SignalMessage
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SessionRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.state.impl.InMemorySignalProtocolStore
import org.json.JSONArray
import org.json.JSONObject
import org.signal.libsignal.protocol.util.Medium
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object JayraSignalManager {
    private const val PREF_DEVICE_ID = "sig_dev_id_v2"
    private const val PREF_IDENTITY = "sig_identity_v1"
    private const val PREF_REG_ID = "sig_reg_id_v1"
    private const val PREF_SPK_ID = "sig_spk_id_v2"
    private const val PREF_SPK_TS = "sig_spk_ts_v2"
    private const val PREF_SPK_PREFIX = "sig_spk_rec_v2_"
    private const val PREF_KYBER_ID = "sig_kpk_id_v2"
    private const val PREF_KYBER_PREFIX = "sig_kpk_rec_v2_"
    private const val PREF_OPK_IDS = "sig_opk_ids_v2"
    private const val PREF_OPK_NEXT_ID = "sig_opk_next_v2"
    private const val PREF_PREKEY_PREFIX = "sig_opk_v2_"
    private const val PREF_SESSION_PREFIX = "sig_sess_v2_"
    private const val PREF_TRUSTED_ID_PREFIX = "sig_trust_v2_"
    private const val PREF_PEER_DEVID_PREFIX = "sig_peer_dev_v2_"
    private const val PREF_ID_CHANGED_PREFIX = "sig_id_chg_v2_"
    private const val PREF_BUNDLE_FP_PREFIX = "sig_bundle_fp_v2_"
    private const val PREF_SESSION_PEERS_PREFIX = "sig_session_peers_v2_"
    private const val PREF_VAULT_SECRET_PREFIX = "sig_vault_secret_v2_"
    private const val PREF_VAULT_EC_PRIV_PREFIX = "sig_vault_ec_priv_v2_"
    private const val PREF_VAULT_EC_PUB_PREFIX = "sig_vault_ec_pub_v2_"
    private const val PREF_DEC_CACHE_PREFIX = "sig_dec_cache_v2_"
    private const val PBKDF2_ITERATIONS = 100_000
    private const val VAULT_V2_MAX_SESSION_BYTES = 250_000
    private const val MAX_MEMORY_CACHE_ENTRIES = 512

    private const val OPK_BATCH_SIZE = 25
    private const val SPK_ROTATE_MILLIS = 7L * 24L * 60L * 60L * 1000L

    private val mutex = Mutex()
    private val vaultSecrets = ConcurrentHashMap<String, ByteArray>()
    private val pendingVaultPasswords = ConcurrentHashMap<String, String>()
    private val decryptedCache = ConcurrentHashMap<String, String>()
    private val cachedRemoteVaultPubs = ConcurrentHashMap<String, String>()
    private val cachedBundleSnaps = ConcurrentHashMap<String, Pair<Long, com.google.firebase.firestore.DocumentSnapshot>>()
    private fun fetchPeerBundleCached(targetUid: String, firestore: FirebaseFirestore, maxAgeMs: Long = 30_000L): com.google.firebase.firestore.DocumentSnapshot? {
        val now = System.currentTimeMillis()
        cachedBundleSnaps[targetUid]?.let { (ts, snap) ->
            if (now - ts < maxAgeMs && snap.exists()) return snap
        }
        val snap = Tasks.await(
            firestore.collection("users").document(targetUid)
                .collection("signal_keys").document("bundle").get(),
            8,
            TimeUnit.SECONDS
        )
        if (snap.exists()) {
            cachedBundleSnaps[targetUid] = now to snap
            snap.getString("vaultEcPub")?.takeIf { it.isNotBlank() }?.let {
                cachedRemoteVaultPubs[targetUid] = it
            }
        }
        return snap
    }
    private val _lockedVaultUid = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val lockedVaultUid: kotlinx.coroutines.flow.StateFlow<String?> = _lockedVaultUid
    @Volatile private var lastVaultSyncAt = 0L
    @Volatile private var lastFirestoreRef: FirebaseFirestore? = null

    @Volatile private var cachedUid: String? = null
    @Volatile private var store: InMemorySignalProtocolStore? = null

    fun resetMemoryCache() {
        cachedUid = null
        store = null
        decryptedCache.clear()
    }

    fun clearAllCachesForTest() {
        resetMemoryCache()
        vaultSecrets.clear()
        pendingVaultPasswords.clear()
        cachedRemoteVaultPubs.clear()
        cachedBundleSnaps.clear()
        _lockedVaultUid.value = null
    }

    fun rememberVaultPassword(uid: String, password: String) {
        if (uid.isNotBlank() && uid != "user_telegram_me" && password.isNotBlank()) {
            pendingVaultPasswords[uid] = password
        }
    }

    fun hasLocalVaultSecret(uid: String, context: Context? = JayraApp.appContextOrNull()): Boolean {
        if (uid.isBlank() || uid == "user_telegram_me") return false
        if (vaultSecrets.containsKey(uid)) return true
        val appCtx = context?.applicationContext ?: return false
        val savedB64 = EncryptionHelper.getEncryptedPref(appCtx, "$PREF_VAULT_SECRET_PREFIX$uid") ?: return false
        val decoded = runCatching { unb64(savedB64) }.getOrNull() ?: return false
        if (decoded.size == 32) {
            vaultSecrets[uid] = decoded
            return true
        }
        return false
    }

    private fun getOrCreateVaultSecret(uid: String, context: Context? = JayraApp.appContextOrNull()): ByteArray {
        require(uid.isNotBlank()) { "UID tidak boleh kosong untuk vault E2EE" }
        vaultSecrets[uid]?.let { return it }
        synchronized(vaultSecrets) {
            vaultSecrets[uid]?.let { return it }
            val appCtx = context?.applicationContext
            if (appCtx != null) {
                val savedB64 = EncryptionHelper.getEncryptedPref(appCtx, "$PREF_VAULT_SECRET_PREFIX$uid")
                if (!savedB64.isNullOrBlank()) {
                    val decoded = runCatching { unb64(savedB64) }.getOrNull()
                    if (decoded != null && decoded.size == 32) {
                        vaultSecrets[uid] = decoded
                        return decoded
                    }
                }
            }
            val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
            if (appCtx != null) {
                // Best-effort persistence: saveEncryptedPref throws
                // IllegalStateException when AndroidKeyStore is unavailable
                // (e.g. Robolectric unit tests). The in-memory vaultSecrets
                // cache below remains authoritative for this process, so a
                // storage failure must not fail encryption itself.
                runCatching {
                    EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_VAULT_SECRET_PREFIX$uid", b64(fresh))
                }
            }
            vaultSecrets[uid] = fresh
            return fresh
        }
    }

    fun initVault(context: Context, uid: String) {
        if (uid.isBlank() || uid == "user_telegram_me") return
        getOrCreateVaultSecret(uid, context.applicationContext)
    }

    fun exportVaultRecoveryKey(context: Context, uid: String): String {
        val secret = getOrCreateVaultSecret(uid, context.applicationContext)
        return b64(secret)
    }

    fun importVaultRecoveryKey(context: Context, uid: String, recoveryKeyB64: String): Boolean {
        val raw = runCatching { unb64(recoveryKeyB64.trim()) }.getOrNull() ?: return false
        if (raw.size != 32) return false
        val appCtx = context.applicationContext
        synchronized(vaultSecrets) {
            // Best-effort persistence (see getOrCreateVaultSecret): never let
            // an unavailable AndroidKeyStore fail the in-memory import.
            runCatching {
                EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_VAULT_SECRET_PREFIX$uid", b64(raw))
            }
            vaultSecrets[uid] = raw.copyOf()
        }
        return true
    }

    private fun deriveAccountVaultKey(uid: String, context: Context? = JayraApp.appContextOrNull()): SecretKey {
        val masterSecret = getOrCreateVaultSecret(uid, context)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(masterSecret, "HmacSHA256"))
        val derived = mac.doFinal("JAYRA_E2EE_VAULT_V2:$uid".toByteArray(Charsets.UTF_8))
        return SecretKeySpec(derived, "AES")
    }

    fun encryptWithAccountKey(
        uid: String,
        plainBytes: ByteArray,
        context: Context? = JayraApp.appContextOrNull()
    ): Pair<String, String> {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveAccountVaultKey(uid, context), GCMParameterSpec(128, iv))
        val out = cipher.doFinal(plainBytes)
        return b64(out) to b64(iv)
    }

    fun decryptWithAccountKey(
        uid: String,
        cipherB64: String,
        ivB64: String,
        context: Context? = JayraApp.appContextOrNull()
    ): ByteArray {
        val appCtx = context?.applicationContext
        if (appCtx != null && !hasLocalVaultSecret(uid, appCtx)) {
            throw IllegalStateException("Vault E2EE belum terbuka untuk uid=$uid")
        }
        val (cipherBytes, ivBytes) = decodeGcmCiphertext(cipherB64, ivB64, "Vault")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveAccountVaultKey(uid, context), GCMParameterSpec(128, ivBytes))
        return cipher.doFinal(cipherBytes)
    }

    /**
     * Validates GCM ciphertext/IV lengths before touching Cipher, converting
     * opaque provider errors (e.g. IllegalBlockSizeException on truncated
     * input) into a diagnosable message with the actual sizes.
     */
    private fun decodeGcmCiphertext(cipherB64: String, ivB64: String, label: String): Pair<ByteArray, ByteArray> {
        val cipherBytes = runCatching { unb64(cipherB64) }
            .getOrElse { throw IllegalStateException("$label ciphertext bukan Base64 valid", it) }
        val ivBytes = runCatching { unb64(ivB64) }
            .getOrElse { throw IllegalStateException("$label IV bukan Base64 valid", it) }
        require(ivBytes.size == 12) { "$label IV tidak valid: ${ivBytes.size} byte (wajib 12)" }
        require(cipherBytes.size >= 16) {
            "$label ciphertext terlalu pendek: ${cipherBytes.size} byte (minimum 16 byte tag)"
        }
        return cipherBytes to ivBytes
    }

    /**
     * Normalizes the advertised one-time pre-key pair from a peer bundle to
     * libsignal's both-or-neither rule. libsignal's native PreKeyBundle takes
     * a primitive int id where "neither" is `preKeyId = NULL_PRE_KEY_ID (-1)`
     * together with a null public key; pairing any other id (the old code
     * used [Medium.MAX_VALUE], the Firestore "none" sentinel) with a null
     * public key threw "Must supply both or neither of prekey and
     * prekey_id" and failed the send.
     *
     * @return the real pre-key id when a public key is present AND the id is
     * usable, otherwise [PreKeyBundle.NULL_PRE_KEY_ID].
     */
    internal fun resolveOneTimePreKeyId(advertisedId: Int?, hasPublicKey: Boolean): Int {
        return if (hasPublicKey && advertisedId != null &&
            advertisedId != Medium.MAX_VALUE && advertisedId != PreKeyBundle.NULL_PRE_KEY_ID
        ) {
            advertisedId
        } else {
            PreKeyBundle.NULL_PRE_KEY_ID
        }
    }

    fun encryptSenderCopy(myUid: String, plainText: String): Pair<String, String> {
        return encryptWithAccountKey(myUid, plainText.toByteArray(Charsets.UTF_8))
    }

    fun decryptSenderCopy(myUid: String, cipherB64: String, ivB64: String): String {
        return String(decryptWithAccountKey(myUid, cipherB64, ivB64), Charsets.UTF_8)
    }

    fun deriveKeyFromPassword(password: String, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): SecretKey {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val block1 = ByteArray(salt.size + 4)
        System.arraycopy(salt, 0, block1, 0, salt.size)
        block1[salt.size] = 0
        block1[salt.size + 1] = 0
        block1[salt.size + 2] = 0
        block1[salt.size + 3] = 1
        var u = mac.doFinal(block1)
        val out = u.copyOf()
        for (i in 1 until iterations) {
            u = mac.doFinal(u)
            for (j in out.indices) {
                out[j] = (out[j].toInt() xor u[j].toInt()).toByte()
            }
        }
        return SecretKeySpec(out, "AES")
    }

    private fun getOrCreateVaultEcKeyPair(uid: String, context: Context? = JayraApp.appContextOrNull()): Pair<PrivateKey, PublicKey> {
        val appCtx = context?.applicationContext
        val kf = KeyFactory.getInstance("EC")
        if (appCtx != null) {
            val privB64 = EncryptionHelper.getEncryptedPref(appCtx, "$PREF_VAULT_EC_PRIV_PREFIX$uid")
            val pubB64 = EncryptionHelper.getEncryptedPref(appCtx, "$PREF_VAULT_EC_PUB_PREFIX$uid")
            if (!privB64.isNullOrBlank() && !pubB64.isNullOrBlank()) {
                val restored = runCatching {
                    val priv = kf.generatePrivate(PKCS8EncodedKeySpec(unb64(privB64)))
                    val pub = kf.generatePublic(X509EncodedKeySpec(unb64(pubB64)))
                    priv to pub
                }.getOrNull()
                if (restored != null) return restored
            }
        }
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        val kp: KeyPair = kpg.generateKeyPair()
        if (appCtx != null) {
            // Best-effort persistence (see getOrCreateVaultSecret).
            runCatching {
                EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_VAULT_EC_PRIV_PREFIX$uid", b64(kp.private.encoded))
                EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_VAULT_EC_PUB_PREFIX$uid", b64(kp.public.encoded))
            }
        }
        return kp.private to kp.public
    }

    fun getVaultPublicKeyB64(uid: String, context: Context? = JayraApp.appContextOrNull()): String {
        val (_, pub) = getOrCreateVaultEcKeyPair(uid, context)
        return b64(pub.encoded)
    }

    fun getRemoteVaultPublicKey(peerUid: String, firestore: FirebaseFirestore): String? {
        if (peerUid.isBlank()) return null
        cachedRemoteVaultPubs[peerUid]?.takeIf { it.isNotBlank() }?.let { return it }
        val snap = runCatching {
            Tasks.await(
                firestore.collection("users").document(peerUid)
                    .collection("signal_keys").document("bundle").get(),
                8,
                TimeUnit.SECONDS
            )
        }.getOrNull()
        return snap?.getString("vaultEcPub")?.takeIf { it.isNotBlank() }?.also {
            cachedRemoteVaultPubs[peerUid] = it
        }
    }

    fun encryptRecipientVaultCopy(
        recipientVaultPubB64: String,
        plainText: String
    ): Triple<String, String, String> {
        val kf = KeyFactory.getInstance("EC")
        val recipientPub = kf.generatePublic(X509EncodedKeySpec(unb64(recipientVaultPubB64)))
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        val ephKp = kpg.generateKeyPair()

        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(ephKp.private)
        ka.doPhase(recipientPub, true)
        val shared = ka.generateSecret()

        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("JAYRA_RECIPIENT_VAULT_V1".toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val aesKey = SecretKeySpec(mac.doFinal(shared), "AES")

        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
        val out = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Triple(b64(out), b64(iv), b64(ephKp.public.encoded))
    }

    fun decryptRecipientVaultCopy(
        myUid: String,
        cipherB64: String,
        ivB64: String,
        ephemeralPubB64: String,
        context: Context? = JayraApp.appContextOrNull()
    ): String {
        val appCtx = context?.applicationContext
        if (appCtx != null && EncryptionHelper.getEncryptedPref(appCtx, "$PREF_VAULT_EC_PRIV_PREFIX$myUid").isNullOrBlank()) {
            throw IllegalStateException("Kunci EC vault belum dipulihkan untuk uid=$myUid")
        }
        val (myPriv, _) = getOrCreateVaultEcKeyPair(myUid, context)
        val kf = KeyFactory.getInstance("EC")
        val ephPub = kf.generatePublic(X509EncodedKeySpec(unb64(ephemeralPubB64)))

        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(myPriv)
        ka.doPhase(ephPub, true)
        val shared = ka.generateSecret()

        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("JAYRA_RECIPIENT_VAULT_V1".toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val aesKey = SecretKeySpec(mac.doFinal(shared), "AES")

        val (cipherBytes, ivBytes) = decodeGcmCiphertext(cipherB64, ivB64, "RecipientVault")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, ivBytes))
        val plainBytes = cipher.doFinal(cipherBytes)
        return String(plainBytes, Charsets.UTF_8)
    }

    private fun unwrapVaultWithPassword(
        appCtx: Context,
        uid: String,
        password: String,
        snap: com.google.firebase.firestore.DocumentSnapshot
    ): Boolean {
        val wrappedCipher = snap.getString("wrappedVaultSecret") ?: return false
        val wrappedIv = snap.getString("wrappedVaultIv") ?: return false
        val saltB64 = snap.getString("vaultSalt") ?: return false
        if (wrappedCipher.isBlank() || wrappedIv.isBlank() || saltB64.isBlank()) return false
        return runCatching {
            val kek = deriveKeyFromPassword(password, unb64(saltB64))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(128, unb64(wrappedIv)))
            val rawSecret = cipher.doFinal(unb64(wrappedCipher))
            require(rawSecret.size == 32)
            synchronized(vaultSecrets) {
                EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_VAULT_SECRET_PREFIX$uid", b64(rawSecret))
                vaultSecrets[uid] = rawSecret
            }
            val ecBlob = snap.getString("vaultEcPrivBlob")
            val ecIv = snap.getString("vaultEcPrivIv")
            val ecPub = snap.getString("vaultEcPub")
            if (!ecBlob.isNullOrBlank() && !ecIv.isNullOrBlank() && !ecPub.isNullOrBlank()) {
                val ecPrivBytes = decryptWithAccountKey(uid, ecBlob, ecIv, appCtx)
                EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_VAULT_EC_PRIV_PREFIX$uid", b64(ecPrivBytes))
                EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_VAULT_EC_PUB_PREFIX$uid", ecPub)
            }
            true
        }.getOrDefault(false)
    }

    suspend fun syncPasswordWrappedVault(
        context: Context,
        uid: String,
        password: String,
        firestore: FirebaseFirestore
    ): Boolean {
        if (uid.isBlank() || uid == "user_telegram_me" || password.isBlank()) return false
        lastFirestoreRef = firestore
        rememberVaultPassword(uid, password)
        val appCtx = context.applicationContext
        val vaultRef = firestore.collection("users").document(uid)
            .collection("signal_vault").document("primary")
        val snap = runCatching {
            Tasks.await(vaultRef.get(com.google.firebase.firestore.Source.SERVER), 10, TimeUnit.SECONDS)
        }.recoverCatching {
            Tasks.await(vaultRef.get(), 10, TimeUnit.SECONDS)
        }.getOrElse { err ->
            Log.w("JayraSignal", "Gagal baca cloud vault uid=$uid (abort tanpa overwrite): ${err.message}")
            return false
        }

        if (snap.exists()) {
            val hasWrapped = !snap.getString("wrappedVaultSecret").isNullOrBlank()
            val hasIdentity = !snap.getString("identityBlob").isNullOrBlank()
            if (hasWrapped) {
                val restored = unwrapVaultWithPassword(appCtx, uid, password, snap)
                if (restored) {
                    _lockedVaultUid.value = null
                    if (snap.getString("vaultEcPrivBlob").isNullOrBlank()) {
                        val (ecPriv, ecPub) = getOrCreateVaultEcKeyPair(uid, appCtx)
                        val (ecPrivBlob, ecPrivIv) = encryptWithAccountKey(uid, ecPriv.encoded, appCtx)
                        runCatching {
                            Tasks.await(
                                vaultRef.set(
                                    mapOf(
                                        "vaultEcPrivBlob" to ecPrivBlob,
                                        "vaultEcPrivIv" to ecPrivIv,
                                        "vaultEcPub" to b64(ecPub.encoded),
                                        "vaultVersion" to 3
                                    ),
                                    SetOptions.merge()
                                )
                            )
                        }
                    }
                    restoreOrPublishKeys(appCtx, uid, firestore)
                    return true
                } else {
                    // Password changed/mismatch: NEVER overwrite existing encrypted vault!
                    Log.w("JayraSignal", "Cloud vault terkunci (password tidak cocok) uid=$uid; menahan overwrite")
                    _lockedVaultUid.value = uid
                    return false
                }
            } else if (hasIdentity && !hasLocalVaultSecret(uid, appCtx)) {
                Log.w("JayraSignal", "Cloud vault legacy terkunci uid=$uid; menahan overwrite")
                _lockedVaultUid.value = uid
                return false
            }
        }

        val secret = getOrCreateVaultSecret(uid, appCtx)
        val (ecPriv, ecPub) = getOrCreateVaultEcKeyPair(uid, appCtx)
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val kek = deriveKeyFromPassword(password, salt)
        val wrapIv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val wrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
        wrapCipher.init(Cipher.ENCRYPT_MODE, kek, GCMParameterSpec(128, wrapIv))
        val wrappedBytes = wrapCipher.doFinal(secret)
        val (ecPrivBlob, ecPrivIv) = encryptWithAccountKey(uid, ecPriv.encoded, appCtx)

        Tasks.await(
            vaultRef.set(
                mapOf(
                    "wrappedVaultSecret" to b64(wrappedBytes),
                    "wrappedVaultIv" to b64(wrapIv),
                    "vaultSalt" to b64(salt),
                    "vaultEcPrivBlob" to ecPrivBlob,
                    "vaultEcPrivIv" to ecPrivIv,
                    "vaultEcPub" to b64(ecPub.encoded),
                    "vaultVersion" to 3
                ),
                SetOptions.merge()
            )
        )
        _lockedVaultUid.value = null
        restoreOrPublishKeys(appCtx, uid, firestore)
        return true
    }

    suspend fun unlockVaultWithRecovery(
        context: Context,
        uid: String,
        secretOrOldPassword: String,
        newLoginPassword: String?,
        firestore: FirebaseFirestore
    ): Boolean {
        if (uid.isBlank() || secretOrOldPassword.isBlank()) return false
        val appCtx = context.applicationContext
        val vaultRef = firestore.collection("users").document(uid)
            .collection("signal_vault").document("primary")
        val snap = runCatching { Tasks.await(vaultRef.get(), 10, TimeUnit.SECONDS) }.getOrNull() ?: return false
        if (!snap.exists()) return false

        var unlocked = unwrapVaultWithPassword(appCtx, uid, secretOrOldPassword, snap)
        if (!unlocked) {
            val rawRecovery = runCatching { unb64(secretOrOldPassword.trim()) }.getOrNull()
            if (rawRecovery != null && rawRecovery.size == 32) {
                val encBlob = snap.getString("identityBlob").orEmpty()
                val encIv = snap.getString("identityIv").orEmpty()
                unlocked = runCatching {
                    synchronized(vaultSecrets) {
                        vaultSecrets[uid] = rawRecovery.copyOf()
                        EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_VAULT_SECRET_PREFIX$uid", b64(rawRecovery))
                    }
                    if (encBlob.isNotBlank() && encIv.isNotBlank()) {
                        decryptWithAccountKey(uid, encBlob, encIv, appCtx)
                    }
                    val ecBlob = snap.getString("vaultEcPrivBlob")
                    val ecIv = snap.getString("vaultEcPrivIv")
                    val ecPub = snap.getString("vaultEcPub")
                    if (!ecBlob.isNullOrBlank() && !ecIv.isNullOrBlank() && !ecPub.isNullOrBlank()) {
                        val ecPrivBytes = decryptWithAccountKey(uid, ecBlob, ecIv, appCtx)
                        EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_VAULT_EC_PRIV_PREFIX$uid", b64(ecPrivBytes))
                        EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_VAULT_EC_PUB_PREFIX$uid", ecPub)
                    }
                    true
                }.getOrElse {
                    vaultSecrets.remove(uid)
                    EncryptionHelper.removeEncryptedPref(appCtx, "$PREF_VAULT_SECRET_PREFIX$uid")
                    false
                }
            }
        }
        if (!unlocked) return false

        _lockedVaultUid.value = null
        val rewrapPw = newLoginPassword?.takeIf { it.isNotBlank() } ?: pendingVaultPasswords[uid]
        if (!rewrapPw.isNullOrBlank()) {
            val secret = getOrCreateVaultSecret(uid, appCtx)
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val kek = deriveKeyFromPassword(rewrapPw, salt)
            val wrapIv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val wrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
            wrapCipher.init(Cipher.ENCRYPT_MODE, kek, GCMParameterSpec(128, wrapIv))
            val wrappedBytes = wrapCipher.doFinal(secret)
            runCatching {
                Tasks.await(
                    vaultRef.set(
                        mapOf(
                            "wrappedVaultSecret" to b64(wrappedBytes),
                            "wrappedVaultIv" to b64(wrapIv),
                            "vaultSalt" to b64(salt)
                        ),
                        SetOptions.merge()
                    )
                )
            }
        }
        restoreOrPublishKeys(appCtx, uid, firestore)
        return true
    }

    suspend fun resetLockedVault(
        context: Context,
        uid: String,
        newLoginPassword: String?,
        firestore: FirebaseFirestore
    ) {
        if (uid.isBlank()) return
        val appCtx = context.applicationContext
        mutex.withLock {
            resetMemoryCache()
            vaultSecrets.remove(uid)
            EncryptionHelper.removeEncryptedPref(appCtx, "$PREF_VAULT_SECRET_PREFIX$uid")
            EncryptionHelper.removeEncryptedPref(appCtx, "$PREF_VAULT_EC_PRIV_PREFIX$uid")
            EncryptionHelper.removeEncryptedPref(appCtx, "$PREF_VAULT_EC_PUB_PREFIX$uid")
            EncryptionHelper.removeEncryptedPref(appCtx, "${PREF_IDENTITY}_$uid")
            EncryptionHelper.removeEncryptedPref(appCtx, "${PREF_REG_ID}_$uid")
        }
        val pw = newLoginPassword?.takeIf { it.isNotBlank() } ?: pendingVaultPasswords[uid]
        if (!pw.isNullOrBlank()) {
            val secret = getOrCreateVaultSecret(uid, appCtx)
            val (ecPriv, ecPub) = getOrCreateVaultEcKeyPair(uid, appCtx)
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val kek = deriveKeyFromPassword(pw, salt)
            val wrapIv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val wrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
            wrapCipher.init(Cipher.ENCRYPT_MODE, kek, GCMParameterSpec(128, wrapIv))
            val wrappedBytes = wrapCipher.doFinal(secret)
            val (ecPrivBlob, ecPrivIv) = encryptWithAccountKey(uid, ecPriv.encoded, appCtx)
            Tasks.await(
                firestore.collection("users").document(uid)
                    .collection("signal_vault").document("primary")
                    .set(
                        mapOf(
                            "wrappedVaultSecret" to b64(wrappedBytes),
                            "wrappedVaultIv" to b64(wrapIv),
                            "vaultSalt" to b64(salt),
                            "vaultEcPrivBlob" to ecPrivBlob,
                            "vaultEcPrivIv" to ecPrivIv,
                            "vaultEcPub" to b64(ecPub.encoded),
                            "vaultVersion" to 3
                        )
                    )
            )
        }
        _lockedVaultUid.value = null
        restoreOrPublishKeys(appCtx, uid, firestore)
    }

    private fun computeDecryptCacheKey(myUid: String, senderUid: String, cipherBase64: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$myUid|$senderUid|$cipherBase64".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun rememberDecryptedPlaintext(appCtx: Context, myUid: String, cacheKey: String, plainText: String) {
        if (decryptedCache.size >= MAX_MEMORY_CACHE_ENTRIES) {
            decryptedCache.clear()
        }
        decryptedCache[cacheKey] = plainText
        // Best-effort persistence (see getOrCreateVaultSecret): the plaintext
        // is already cached in memory, so a storage failure must not fail
        // the decrypt that produced it.
        runCatching {
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_DEC_CACHE_PREFIX}${myUid}_$cacheKey", plainText)
        }
    }

    // ------------------------------------------------------------------
    // Vault v2: identity + pre-keys + live sessions + trust state.
    // Identity-only backup (v1) could not decrypt pre-reinstall WHISPER
    // messages because ratchet sessions were lost; v2 restores them so chat
    // history remains readable after reinstall / device change.
    // ------------------------------------------------------------------

    internal class SignalVaultData(
        val identityBytes: ByteArray,
        val signedPreKeys: Map<Int, ByteArray>,
        val currentSignedPreKeyId: Int,
        val kyberPreKeys: Map<Int, ByteArray>,
        val currentKyberPreKeyId: Int,
        val oneTimePreKeys: Map<Int, ByteArray>,
        val sessions: Map<String, ByteArray>,
        val trustedIds: Map<String, String>,
        val peerDevIds: Map<String, Int>,
        val vaultEcPrivBytes: ByteArray? = null,
        val vaultEcPubB64: String? = null
    )

    internal fun encodeVaultV2(data: SignalVaultData): String {
        fun bytesMap(map: Map<Int, ByteArray>): JSONObject {
            val obj = JSONObject()
            map.forEach { (id, bytes) -> obj.put(id.toString(), b64(bytes)) }
            return obj
        }
        val sessionsObj = JSONObject()
        data.sessions.forEach { (key, bytes) -> sessionsObj.put(key, b64(bytes)) }
        val trustedObj = JSONObject()
        data.trustedIds.forEach { (uid, b64Id) -> trustedObj.put(uid, b64Id) }
        val peerDevObj = JSONObject()
        data.peerDevIds.forEach { (uid, dev) -> peerDevObj.put(uid, dev) }
        val root = JSONObject()
            .put("v", 3)
            .put("identity", b64(data.identityBytes))
            .put("spk", bytesMap(data.signedPreKeys))
            .put("spkCurrent", data.currentSignedPreKeyId)
            .put("kpk", bytesMap(data.kyberPreKeys))
            .put("kpkCurrent", data.currentKyberPreKeyId)
            .put("opk", bytesMap(data.oneTimePreKeys))
            .put("sessions", sessionsObj)
            .put("trusted", trustedObj)
            .put("peerDevs", peerDevObj)
        if (data.vaultEcPrivBytes != null) {
            root.put("vaultEcPriv", b64(data.vaultEcPrivBytes))
        }
        if (!data.vaultEcPubB64.isNullOrBlank()) {
            root.put("vaultEcPub", data.vaultEcPubB64)
        }
        return root.toString()
    }

    /** Returns null when [bytes] are not a v2 vault payload (e.g. legacy v1 identity-only). */
    internal fun decodeVaultV2(bytes: ByteArray): SignalVaultData? {
        return runCatching {
            val root = JSONObject(String(bytes, Charsets.UTF_8))
            val ver = root.optInt("v", -1)
            require(ver == 2 || ver == 3) { "Not a v2/v3 vault" }
            fun bytesMap(obj: JSONObject): Map<Int, ByteArray> {
                val out = mutableMapOf<Int, ByteArray>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val id = key.toIntOrNull() ?: continue
                    out[id] = unb64(obj.getString(key))
                }
                return out
            }
            fun strMap(obj: JSONObject): Map<String, String> {
                val out = mutableMapOf<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    out[key] = obj.getString(key)
                }
                return out
            }
            val sessionsObj = root.optJSONObject("sessions") ?: JSONObject()
            val sessions = mutableMapOf<String, ByteArray>()
            val sKeys = sessionsObj.keys()
            while (sKeys.hasNext()) {
                val key = sKeys.next()
                sessions[key] = unb64(sessionsObj.getString(key))
            }
            val peerDevObj = root.optJSONObject("peerDevs") ?: JSONObject()
            val peerDevs = mutableMapOf<String, Int>()
            val pKeys = peerDevObj.keys()
            while (pKeys.hasNext()) {
                val key = pKeys.next()
                peerDevs[key] = peerDevObj.getInt(key)
            }
            val ecPrivStr = root.optString("vaultEcPriv", "")
            val ecPubStr = root.optString("vaultEcPub", "")
            SignalVaultData(
                identityBytes = unb64(root.getString("identity")),
                signedPreKeys = bytesMap(root.optJSONObject("spk") ?: JSONObject()),
                currentSignedPreKeyId = root.optInt("spkCurrent", 1),
                kyberPreKeys = bytesMap(root.optJSONObject("kpk") ?: JSONObject()),
                currentKyberPreKeyId = root.optInt("kpkCurrent", 1),
                oneTimePreKeys = bytesMap(root.optJSONObject("opk") ?: JSONObject()),
                sessions = sessions,
                trustedIds = strMap(root.optJSONObject("trusted") ?: JSONObject()),
                peerDevIds = peerDevs,
                vaultEcPrivBytes = ecPrivStr.takeIf { it.isNotBlank() }?.let { unb64(it) },
                vaultEcPubB64 = ecPubStr.takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }

    /** Applies vault pre-keys/sessions into a store that carries the restored identity. */
    internal fun applyVaultToStore(s: InMemorySignalProtocolStore, data: SignalVaultData) {
        data.signedPreKeys.forEach { (id, bytes) ->
            runCatching { s.storeSignedPreKey(id, SignedPreKeyRecord(bytes)) }
        }
        data.kyberPreKeys.forEach { (id, bytes) ->
            runCatching { s.storeKyberPreKey(id, KyberPreKeyRecord(bytes)) }
        }
        data.oneTimePreKeys.forEach { (id, bytes) ->
            runCatching { s.storePreKey(id, PreKeyRecord(bytes)) }
        }
        data.sessions.forEach { (key, bytes) ->
            val parts = key.split("|")
            if (parts.size == 2) {
                val devId = parts[1].toIntOrNull() ?: return@forEach
                runCatching {
                    s.storeSession(SignalProtocolAddress(parts[0], devId), SessionRecord(bytes))
                }
            }
        }
    }

    private fun collectVaultData(
        appCtx: android.content.Context,
        uid: String,
        s: InMemorySignalProtocolStore
    ): SignalVaultData {
        val spkCurrent = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_SPK_ID}_$uid")?.toIntOrNull() ?: 1
        val signed = mutableMapOf<Int, ByteArray>()
        listOf(spkCurrent, spkCurrent - 1).distinct().filter { it > 0 }.forEach { id ->
            val fromPrefs = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_SPK_PREFIX}${uid}_$id")
                ?.let { runCatching { unb64(it) }.getOrNull() }
            val fromStore = runCatching { s.loadSignedPreKey(id).serialize() }.getOrNull()
            (fromPrefs ?: fromStore)?.let { signed[id] = it }
        }
        val kpkCurrent = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_KYBER_ID}_$uid")?.toIntOrNull() ?: 1
        val kyber = mutableMapOf<Int, ByteArray>()
        listOf(kpkCurrent, kpkCurrent - 1, kpkCurrent - 2).distinct().filter { it > 0 }.forEach { id ->
            val kpkPref = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_KYBER_PREFIX}${uid}_$id")
                ?.let { runCatching { unb64(it) }.getOrNull() }
            val kpkStore = runCatching { s.loadKyberPreKey(id).serialize() }.getOrNull()
            (kpkPref ?: kpkStore)?.let { kyber[id] = it }
        }

        val opks = mutableMapOf<Int, ByteArray>()
        loadActiveOpkIds(appCtx, uid).forEach { id ->
            runCatching { opks[id] = s.loadPreKey(id).serialize() }
        }

        val peerEntries = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_SESSION_PEERS_PREFIX}$uid")
            .orEmpty().split(",").mapNotNull { entry ->
                val parts = entry.trim().split("|")
                if (parts.size == 2 && parts[0].isNotBlank()) {
                    val dev = parts[1].toIntOrNull() ?: return@mapNotNull null
                    parts[0] to dev
                } else {
                    null
                }
            }
        val sessions = mutableMapOf<String, ByteArray>()
        var sessionBytes = 0
        peerEntries.forEach { (peerUid, devId) ->
            val addr = SignalProtocolAddress(peerUid, devId)
            val serialized = runCatching {
                if (s.containsSession(addr)) s.loadSession(addr).serialize() else null
            }.getOrNull() ?: return@forEach
            sessionBytes += serialized.size
            if (sessionBytes <= VAULT_V2_MAX_SESSION_BYTES) {
                sessions["${addr.name}|${addr.deviceId}"] = serialized
            }
        }

        val trusted = mutableMapOf<String, String>()
        val peerDevs = mutableMapOf<String, Int>()
        peerEntries.forEach { (peerUid, devId) ->
            EncryptionHelper.getEncryptedPref(appCtx, "${PREF_TRUSTED_ID_PREFIX}${uid}_$peerUid")
                ?.let { trusted[peerUid] = it }
            peerDevs[peerUid] = devId
        }

        val (ecPriv, ecPub) = getOrCreateVaultEcKeyPair(uid, appCtx)
        return SignalVaultData(
            identityBytes = s.identityKeyPair.serialize(),
            signedPreKeys = signed,
            currentSignedPreKeyId = spkCurrent,
            kyberPreKeys = kyber,
            currentKyberPreKeyId = kpkCurrent,
            oneTimePreKeys = opks,
            sessions = sessions,
            trustedIds = trusted,
            peerDevIds = peerDevs,
            vaultEcPrivBytes = ecPriv.encoded,
            vaultEcPubB64 = b64(ecPub.encoded)
        )
    }

    /**
     * Memulihkan IdentityKeyPair & deviceId dari brankas terenkripsi milik akun saat ganti HP / reinstall APK,
     * lalu memublikasikan bundle terbaru ke Firestore agar sesi E2EE tetap utuh tanpa false key-change.
     */
    suspend fun restoreOrPublishKeys(context: Context, uid: String, firestore: FirebaseFirestore) {
        if (uid.isBlank() || uid == "user_telegram_me") return
        mutex.withLock {
            val appCtx = context.applicationContext
            val localId = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_IDENTITY}_$uid")
            if (localId == null) {
                lastFirestoreRef = firestore
                val vaultSnap = runCatching {
                    Tasks.await(
                        firestore.collection("users").document(uid)
                            .collection("signal_vault").document("primary").get(),
                        10,
                        TimeUnit.SECONDS
                    )
                }.getOrElse { err ->
                    Log.w("JayraSignal", "Gagal cek cloud vault uid=$uid (menunda tanpa overwrite): ${err.message}")
                    return@withLock
                }
                if (!hasLocalVaultSecret(uid, appCtx) && vaultSnap.exists()) {
                    pendingVaultPasswords[uid]?.let { cachedPw ->
                        unwrapVaultWithPassword(appCtx, uid, cachedPw, vaultSnap)
                    }
                }
                val hasCloudVault = vaultSnap.exists() && (
                    !vaultSnap.getString("wrappedVaultSecret").isNullOrBlank() ||
                    !vaultSnap.getString("identityBlob").isNullOrBlank()
                )
                if (hasCloudVault && !hasLocalVaultSecret(uid, appCtx)) {
                    Log.w("JayraSignal", "Cloud vault terkunci untuk uid=$uid; menunda overwrite sampai password unwrap selesai")
                    _lockedVaultUid.value = uid
                    return@withLock
                }
                val encBlob = vaultSnap?.getString("identityBlob")
                val encIv = vaultSnap?.getString("identityIv")
                val savedReg = vaultSnap?.getLong("registrationId")?.toInt()
                val savedDev = vaultSnap?.getLong("deviceId")?.toInt()
                if (!encBlob.isNullOrBlank() && !encIv.isNullOrBlank() && savedReg != null) {
                    runCatching {
                        val rawBytes = decryptWithAccountKey(uid, encBlob, encIv, appCtx)
                        val v2 = decodeVaultV2(rawBytes)
                        if (v2 != null) {
                            // Full restore (reinstall / new device): identity,
                            // pre-keys and live sessions, so existing chat history
                            // remains decryptable — not just future messages.
                            val restoredPair = IdentityKeyPair(v2.identityBytes)
                            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_IDENTITY}_$uid", b64(restoredPair.serialize()))
                            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_REG_ID}_$uid", savedReg.toString())
                            if (savedDev != null && isValidDeviceId(savedDev)) {
                                EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_DEVICE_ID}_$uid", savedDev.toString())
                            }
                            val nowMs = System.currentTimeMillis()
                            v2.signedPreKeys.forEach { (id, bytes) ->
                                EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_SPK_PREFIX}${uid}_$id", b64(bytes))
                            }
                            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_SPK_ID}_$uid", v2.currentSignedPreKeyId.toString())
                            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_SPK_TS}_$uid", nowMs.toString())
                            v2.kyberPreKeys.forEach { (id, bytes) ->
                                EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_KYBER_PREFIX}${uid}_$id", b64(bytes))
                            }
                            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_KYBER_ID}_$uid", v2.currentKyberPreKeyId.toString())
                            v2.oneTimePreKeys.forEach { (id, bytes) ->
                                EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_PREKEY_PREFIX}${uid}_$id", b64(bytes))
                            }
                            val mergedOpkIds = (loadActiveOpkIds(appCtx, uid) + v2.oneTimePreKeys.keys)
                                .distinct().take(OPK_BATCH_SIZE)
                            saveActiveOpkIds(appCtx, uid, mergedOpkIds)
                            v2.sessions.forEach { (key, bytes) ->
                                val parts = key.split("|")
                                if (parts.size == 2) {
                                    EncryptionHelper.saveEncryptedPref(
                                        appCtx,
                                        "${PREF_SESSION_PREFIX}${uid}_${parts[0]}_${parts[1]}",
                                        b64(bytes)
                                    )
                                }
                            }
                            if (v2.sessions.isNotEmpty()) {
                                EncryptionHelper.saveEncryptedPref(
                                    appCtx,
                                    "${PREF_SESSION_PEERS_PREFIX}$uid",
                                    v2.sessions.keys.joinToString(",")
                                )
                            }
                            v2.trustedIds.forEach { (peerUid, b64Id) ->
                                EncryptionHelper.saveEncryptedPref(
                                    appCtx,
                                    "${PREF_TRUSTED_ID_PREFIX}${uid}_$peerUid",
                                    b64Id
                                )
                            }
                            v2.peerDevIds.forEach { (peerUid, dev) ->
                                EncryptionHelper.saveEncryptedPref(
                                    appCtx,
                                    "${PREF_PEER_DEVID_PREFIX}${uid}_$peerUid",
                                    dev.toString()
                                )
                            }
                            if (v2.vaultEcPrivBytes != null && !v2.vaultEcPubB64.isNullOrBlank()) {
                                EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_VAULT_EC_PRIV_PREFIX$uid", b64(v2.vaultEcPrivBytes))
                                EncryptionHelper.saveEncryptedPref(appCtx, "$PREF_VAULT_EC_PUB_PREFIX$uid", v2.vaultEcPubB64)
                            }
                            Log.i("JayraSignal", "Vault v2/v3 restored uid=$uid sessions=${v2.sessions.size} opks=${mergedOpkIds.size}")
                        } else {
                            // Legacy v1 vault: identity-only blob.
                            val restoredPair = IdentityKeyPair(rawBytes)
                            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_IDENTITY}_$uid", b64(restoredPair.serialize()))
                            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_REG_ID}_$uid", savedReg.toString())
                            if (savedDev != null && isValidDeviceId(savedDev)) {
                                EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_DEVICE_ID}_$uid", savedDev.toString())
                            }
                        }
                        resetMemoryCache()
                    }
                }
            }
            val s = getOrCreateStore(appCtx, uid)
            val devId = getOrCreateDeviceId(appCtx, uid)
            val vaultPlain = encodeVaultV2(collectVaultData(appCtx, uid, s)).toByteArray(Charsets.UTF_8)
            val (vaultBlob, vaultIv) = encryptWithAccountKey(uid, vaultPlain)
            runCatching {
                Tasks.await(
                    firestore.collection("users").document(uid)
                        .collection("signal_vault").document("primary")
                        .set(
                            mapOf(
                                "identityBlob" to vaultBlob,
                                "identityIv" to vaultIv,
                                "registrationId" to s.localRegistrationId,
                                "deviceId" to devId,
                                "updatedAt" to System.currentTimeMillis()
                            ),
                            SetOptions.merge()
                        )
                )
            }
            publishBundleInternal(appCtx, uid, s, firestore)
        }
    }

    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun unb64(str: String): ByteArray = Base64.decode(str, Base64.NO_WRAP)

    /**
     * libsignal only accepts device ids in 1..127 (verified empirically against
     * the bundled libsignal: 128 already throws "protocol address is invalid" —
     * and this is NOT Medium.MAX_VALUE, which bounds pre-key ids). The previous
     * generator produced ids up to 900_099, permanently breaking encrypt/decrypt
     * for accounts that drew an out-of-range value.
     */
    internal const val MAX_DEVICE_ID = 127

    internal fun isValidDeviceId(devId: Int): Boolean = devId in 1..MAX_DEVICE_ID

    /**
     * Session-stability fingerprint of a peer bundle. Changes only when the
     * peer's identity, device id, registration id or signed pre-key actually
     * changes (reinstall / rotation) — NOT on Kyber rotation, which happens
     * after every handshake decrypt on the recipient side.
     */
    internal fun bundleFingerprint(
        identityB64: String,
        devId: Int,
        registrationId: Int,
        signedPreKeyPublicB64: String
    ): String = "$identityB64|$devId|$registrationId|$signedPreKeyPublicB64"

    internal fun sanitizeDeviceId(candidate: Int?): Int =
        candidate?.takeIf { isValidDeviceId(it) }
            ?: (SecureRandom().nextInt(MAX_DEVICE_ID) + 1)

    private fun getOrCreateDeviceId(appCtx: Context, uid: String): Int {
        val saved = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_DEVICE_ID}_$uid")?.toIntOrNull()
        if (saved != null && isValidDeviceId(saved)) return saved
        // Missing or legacy out-of-range id: migrate to a valid one and persist.
        // Peers detect the change via the bundle fingerprint and reset sessions,
        // so this self-heals without user-visible key-change errors (identity
        // key itself is unchanged).
        val fresh = sanitizeDeviceId(null)
        EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_DEVICE_ID}_$uid", fresh.toString())
        return fresh
    }

    private fun getOrCreateStore(context: Context, uid: String): InMemorySignalProtocolStore {
        val existing = store
        if (existing != null && cachedUid == uid) return existing

        val appCtx = context.applicationContext
        val savedId = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_IDENTITY}_$uid")
        val savedReg = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_REG_ID}_$uid")?.toIntOrNull()

        val identityPair: IdentityKeyPair
        val regId: Int
        if (savedId != null && savedReg != null) {
            identityPair = IdentityKeyPair(unb64(savedId))
            regId = savedReg
        } else {
            identityPair = IdentityKeyPair.generate()
            regId = SecureRandom().nextInt(16380) + 1
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_IDENTITY}_$uid", b64(identityPair.serialize()))
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_REG_ID}_$uid", regId.toString())
        }

        val s = InMemorySignalProtocolStore(identityPair, regId)

        // SignedPreKey (rotasi otomatis tiap 7 hari)
        var spkId = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_SPK_ID}_$uid")?.toIntOrNull() ?: 1
        val spkTs = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_SPK_TS}_$uid")?.toLongOrNull() ?: 0L
        val spkStr = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_SPK_PREFIX}${uid}_$spkId")
        val now = System.currentTimeMillis()
        if (spkId > 1) {
            val prevSpkStr = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_SPK_PREFIX}${uid}_${spkId - 1}")
            if (prevSpkStr != null) {
                runCatching { s.storeSignedPreKey(spkId - 1, SignedPreKeyRecord(unb64(prevSpkStr))) }
            }
        }
        if (spkStr != null && (now - spkTs) < SPK_ROTATE_MILLIS) {
            val spk = SignedPreKeyRecord(unb64(spkStr))
            s.storeSignedPreKey(spk.id, spk)
        } else {
            if (spkStr != null) {
                s.storeSignedPreKey(spkId, SignedPreKeyRecord(unb64(spkStr)))
                spkId += 1
            }
            val ecPair = ECKeyPair.generate()
            val sig = identityPair.privateKey.calculateSignature(ecPair.publicKey.serialize())
            val spk = SignedPreKeyRecord(spkId, now, ecPair, sig)
            s.storeSignedPreKey(spkId, spk)
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_SPK_ID}_$uid", spkId.toString())
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_SPK_TS}_$uid", now.toString())
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_SPK_PREFIX}${uid}_$spkId", b64(spk.serialize()))
        }

        // KyberPreKey (PQXDH) — muat juga 2 versi sebelumnya untuk pesan PreKey in-flight
        val kpkId = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_KYBER_ID}_$uid")?.toIntOrNull() ?: 1
        listOf(kpkId - 2, kpkId - 1).filter { it > 0 }.forEach { prevId ->
            EncryptionHelper.getEncryptedPref(appCtx, "${PREF_KYBER_PREFIX}${uid}_$prevId")?.let { prevRaw ->
                runCatching { s.storeKyberPreKey(prevId, KyberPreKeyRecord(unb64(prevRaw))) }
            }
        }
        val kpkStr = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_KYBER_PREFIX}${uid}_$kpkId")
        if (kpkStr != null) {
            val kpk = KyberPreKeyRecord(unb64(kpkStr))
            s.storeKyberPreKey(kpk.id, kpk)
        } else {
            val kemPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
            val sig = identityPair.privateKey.calculateSignature(kemPair.publicKey.serialize())
            val kpk = KyberPreKeyRecord(kpkId, now, kemPair, sig)
            s.storeKyberPreKey(kpkId, kpk)
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_KYBER_ID}_$uid", kpkId.toString())
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_KYBER_PREFIX}${uid}_$kpkId", b64(kpk.serialize()))
        }

        // One-Time PreKey batch (persist semua ID aktif)
        val activeIds = loadActiveOpkIds(appCtx, uid).toMutableList()
        for (id in activeIds.toList()) {
            val raw = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_PREKEY_PREFIX}${uid}_$id")
            if (raw != null) {
                s.storePreKey(id, PreKeyRecord(unb64(raw)))
            } else {
                activeIds.remove(id)
            }
        }
        if (activeIds.isEmpty()) {
            refillOpks(appCtx, uid, s, activeIds)
        } else {
            saveActiveOpkIds(appCtx, uid, activeIds)
        }

        cachedUid = uid
        store = s
        return s
    }

    private fun loadActiveOpkIds(appCtx: Context, uid: String): List<Int> {
        val raw = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_OPK_IDS}_$uid").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(",").mapNotNull { it.trim().toIntOrNull() }
    }

    private fun saveActiveOpkIds(appCtx: Context, uid: String, ids: List<Int>) {
        EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_OPK_IDS}_$uid", ids.joinToString(","))
    }

    private fun refillOpks(
        appCtx: Context,
        uid: String,
        s: InMemorySignalProtocolStore,
        activeIds: MutableList<Int>
    ) {
        var nextId = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_OPK_NEXT_ID}_$uid")?.toIntOrNull() ?: 1
        while (activeIds.size < OPK_BATCH_SIZE) {
            val id = nextId++
            if (nextId >= Medium.MAX_VALUE) nextId = 1
            val rec = PreKeyRecord(id, ECKeyPair.generate())
            s.storePreKey(id, rec)
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_PREKEY_PREFIX}${uid}_$id", b64(rec.serialize()))
            activeIds.add(id)
        }
        EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_OPK_NEXT_ID}_$uid", nextId.toString())
        saveActiveOpkIds(appCtx, uid, activeIds)
    }

    private fun rotateKyberKey(appCtx: Context, uid: String, s: InMemorySignalProtocolStore): Int {
        val oldId = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_KYBER_ID}_$uid")?.toIntOrNull() ?: 1
        val newId = if (oldId + 1 >= Medium.MAX_VALUE) 1 else oldId + 1
        val kemPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
        val sig = s.identityKeyPair.privateKey.calculateSignature(kemPair.publicKey.serialize())
        val kpk = KyberPreKeyRecord(newId, System.currentTimeMillis(), kemPair, sig)
        s.storeKyberPreKey(newId, kpk)
        EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_KYBER_ID}_$uid", newId.toString())
        EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_KYBER_PREFIX}${uid}_$newId", b64(kpk.serialize()))
        return newId
    }

    private fun loadSessionIfNeeded(context: Context, uid: String, s: InMemorySignalProtocolStore, addr: SignalProtocolAddress) {
        if (s.containsSession(addr)) return
        val raw = EncryptionHelper.getEncryptedPref(context.applicationContext, "${PREF_SESSION_PREFIX}${uid}_${addr.name}_${addr.deviceId}")
        if (raw != null) {
            s.storeSession(addr, SessionRecord(unb64(raw)))
        }
    }

    private fun persistSession(context: Context, uid: String, s: InMemorySignalProtocolStore, addr: SignalProtocolAddress) {
        if (s.containsSession(addr)) {
            val appCtx = context.applicationContext
            val rec = s.loadSession(addr)
            EncryptionHelper.saveEncryptedPref(
                appCtx,
                "${PREF_SESSION_PREFIX}${uid}_${addr.name}_${addr.deviceId}",
                b64(rec.serialize())
            )
            // Track the peer list so collectVaultData can back up live sessions
            // for reinstall/device-change recovery.
            val peersKey = "${PREF_SESSION_PEERS_PREFIX}$uid"
            val entry = "${addr.name}|${addr.deviceId}"
            val existing = EncryptionHelper.getEncryptedPref(appCtx, peersKey).orEmpty()
            if (existing.split(",").none { it.trim() == entry }) {
                val merged = (existing.split(",").map { it.trim() }.filter { it.isNotBlank() } + entry)
                    .distinct().joinToString(",")
                EncryptionHelper.saveEncryptedPref(appCtx, peersKey, merged)
            }
            val nowMs = System.currentTimeMillis()
            val dbRef = lastFirestoreRef
            if (dbRef != null && nowMs - lastVaultSyncAt > 15_000L && hasLocalVaultSecret(uid, appCtx)) {
                lastVaultSyncAt = nowMs
                runCatching {
                    val vaultPlain = encodeVaultV2(collectVaultData(appCtx, uid, s)).toByteArray(Charsets.UTF_8)
                    val (vaultBlob, vaultIv) = encryptWithAccountKey(uid, vaultPlain, appCtx)
                    dbRef.collection("users").document(uid)
                        .collection("signal_vault").document("primary")
                        .set(
                            mapOf(
                                "identityBlob" to vaultBlob,
                                "identityIv" to vaultIv,
                                "registrationId" to s.localRegistrationId,
                                "deviceId" to getOrCreateDeviceId(appCtx, uid),
                                "updatedAt" to nowMs
                            ),
                            SetOptions.merge()
                        )
                }
            }
        }
    }

    fun hasIdentityChanged(context: Context, myUid: String, targetUid: String): Boolean {
        return EncryptionHelper.getEncryptedPref(context.applicationContext, "${PREF_ID_CHANGED_PREFIX}${myUid}_$targetUid") == "1"
    }

    fun acknowledgeIdentityChange(context: Context, myUid: String, targetUid: String) {
        EncryptionHelper.removeEncryptedPref(context.applicationContext, "${PREF_ID_CHANGED_PREFIX}${myUid}_$targetUid")
    }

    suspend fun trustLatestIdentity(
        context: Context,
        myUid: String,
        targetUid: String,
        firestore: FirebaseFirestore?
    ): Boolean = mutex.withLock {
        // Never throw into UI callers: a failed trust refresh returns false
        // instead of crashing (the previous manual Percayai button could
        // hang forever on an unbounded await and leave its spinner stuck).
        try {
        val appCtx = context.applicationContext
        val s = getOrCreateStore(appCtx, myUid)
        if (firestore != null) {
            val snap = runCatching {
                Tasks.await(
                    firestore.collection("users").document(targetUid)
                        .collection("signal_keys").document("bundle").get(),
                    10,
                    TimeUnit.SECONDS
                )
            }.getOrNull()
            val latestIdB64 = snap?.getString("identityKey")
            val latestDevIdRaw = (snap?.getLong("deviceId") ?: 1L).toInt()
            val latestDevId = if (isValidDeviceId(latestDevIdRaw)) latestDevIdRaw else 1
            if (!latestIdB64.isNullOrBlank()) {
                val oldDevId = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_PEER_DEVID_PREFIX}${myUid}_$targetUid")?.toIntOrNull()
                if (oldDevId != null && isValidDeviceId(oldDevId)) {
                    val oldAddr = SignalProtocolAddress(targetUid, oldDevId)
                    if (s.containsSession(oldAddr)) s.deleteSession(oldAddr)
                }
                val newAddr = SignalProtocolAddress(targetUid, latestDevId)
                if (s.containsSession(newAddr)) s.deleteSession(newAddr)
                EncryptionHelper.removeEncryptedPref(
                    appCtx,
                    "${PREF_SESSION_PREFIX}${myUid}_${newAddr.name}_${newAddr.deviceId}"
                )
                EncryptionHelper.removeEncryptedPref(
                    appCtx,
                    "${PREF_BUNDLE_FP_PREFIX}${myUid}_$targetUid"
                )
                s.saveIdentity(newAddr, IdentityKey(unb64(latestIdB64)))
                EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_TRUSTED_ID_PREFIX}${myUid}_$targetUid", latestIdB64)
                EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_PEER_DEVID_PREFIX}${myUid}_$targetUid", latestDevId.toString())
            }
        }
        EncryptionHelper.removeEncryptedPref(appCtx, "${PREF_ID_CHANGED_PREFIX}${myUid}_$targetUid")
        true
        } catch (e: Exception) {
            Log.e("JayraSignal", "trustLatestIdentity gagal uid=$targetUid", e)
            false
        }
    }

    /**
     * Deterministic 60-digit safety number derived only from the two long-term
     * identity keys (order-independent, same value on both devices).
     */
    fun computeSafetyNumber(myIdentityB64: String, peerIdentityB64: String): String {
        if (myIdentityB64.isBlank() || peerIdentityB64.isBlank()) return ""
        val pair = listOf(myIdentityB64, peerIdentityB64).sorted().joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(pair.toByteArray(Charsets.UTF_8))
        return digest.take(30).joinToString("") { "%02d".format((it.toInt() and 0xFF) % 100) }
            .chunked(5).joinToString(" ")
    }

    /** Public-only identity key base64 (same bytes published to signal_keys). */
    private fun ownPublicIdentityB64(appCtx: Context, uid: String): String? {
        val stored = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_IDENTITY}_$uid") ?: return null
        return runCatching {
            b64(IdentityKeyPair(unb64(stored)).publicKey.serialize())
        }.getOrNull() ?: stored
    }

    fun getSafetyNumber(context: Context, myUid: String, targetUid: String): String? {
        val appCtx = context.applicationContext
        val myIdB64 = ownPublicIdentityB64(appCtx, myUid) ?: return null
        val peerIdB64 = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_TRUSTED_ID_PREFIX}${myUid}_$targetUid") ?: return null
        return computeSafetyNumber(myIdB64, peerIdB64).takeIf { it.isNotBlank() }
    }

    /**
     * Fetches the peer's published identity key from Firestore when the local
     * trust cache is empty, so the safety number is still derived from real
     * key material (never from local ids/timestamps).
     */
    suspend fun fetchSafetyNumber(
        context: Context,
        myUid: String,
        targetUid: String,
        firestore: FirebaseFirestore?
    ): String? {
        if (myUid.isBlank() || targetUid.isBlank()) return null
        val appCtx = context.applicationContext
        val myIdB64 = ownPublicIdentityB64(appCtx, myUid) ?: return null
        val cachedPeer = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_TRUSTED_ID_PREFIX}${myUid}_$targetUid")
        val peerIdB64 = cachedPeer?.takeIf { it.isNotBlank() } ?: runCatching {
            val db = firestore ?: return@runCatching null
            Tasks.await(
                db.collection("users").document(targetUid)
                    .collection("signal_keys").document("bundle").get()
            ).getString("identityKey")?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: return null
        return computeSafetyNumber(myIdB64, peerIdB64).takeIf { it.isNotBlank() }
    }

    suspend fun ensureKeysPublished(context: Context, uid: String, firestore: FirebaseFirestore) {
        restoreOrPublishKeys(context, uid, firestore)
    }

    private fun publishBundleInternal(
        appCtx: Context,
        uid: String,
        s: InMemorySignalProtocolStore,
        firestore: FirebaseFirestore
    ) {
        val devId = getOrCreateDeviceId(appCtx, uid)
        val spkId = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_SPK_ID}_$uid")?.toIntOrNull() ?: 1
        val kpkId = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_KYBER_ID}_$uid")?.toIntOrNull() ?: 1
        val spk = s.loadSignedPreKey(spkId)
        val kpk = s.loadKyberPreKey(kpkId)
        val opkIds = loadActiveOpkIds(appCtx, uid)
        val opk = opkIds.firstOrNull()?.let { id -> runCatching { s.loadPreKey(id) }.getOrNull() }

        val bundle = mutableMapOf<String, Any>(
            "registrationId" to s.localRegistrationId,
            "deviceId" to devId,
            "identityKey" to b64(s.identityKeyPair.publicKey.serialize()),
            "signedPreKeyId" to spk.id,
            "signedPreKeyPublic" to b64(spk.keyPair.publicKey.serialize()),
            "signedPreKeySignature" to b64(spk.signature),
            "kyberPreKeyId" to kpk.id,
            "kyberPreKeyPublic" to b64(kpk.keyPair.publicKey.serialize()),
            "kyberPreKeySignature" to b64(kpk.signature),
            "preKeyId" to (opk?.id ?: Medium.MAX_VALUE),
            "preKeyPublic" to (opk?.let { b64(it.keyPair.publicKey.serialize()) } ?: ""),
            "vaultEcPub" to getVaultPublicKeyB64(uid, appCtx)
        )
        // Reset the single-use OPK claim only when a NEW one-time pre-key is being
        // advertised. Republishing the same OPK (e.g. on app start) must not clear
        // a claim whose PreKey message has not been decrypted yet.
        val existingBundle = runCatching {
            Tasks.await(
                firestore.collection("users").document(uid)
                    .collection("signal_keys").document("bundle").get()
            )
        }.getOrNull()
        val existingPreKeyId = existingBundle?.getLong("preKeyId")?.toInt()
        if (opk == null || existingPreKeyId == null || existingPreKeyId != opk.id) {
            bundle["opkClaimedBy"] = ""
            bundle["opkClaimedAt"] = FieldValue.serverTimestamp()
        }
        Tasks.await(
            firestore.collection("users").document(uid)
                .collection("signal_keys").document("bundle")
                .set(bundle, SetOptions.merge())
        )
    }

    private fun isCompleteRemoteBundle(snap: com.google.firebase.firestore.DocumentSnapshot?): Boolean {
        if (snap == null || !snap.exists()) return false
        // A merely-existing document is not enough: bundles published by
        // older/broken builds may lack required PQXDH fields, and feeding
        // those into SessionBuilder fails obscurely. Treat incomplete
        // bundles as missing so callers surface a clear, retryable error.
        return !snap.getString("identityKey").isNullOrBlank() &&
            !snap.getString("signedPreKeyPublic").isNullOrBlank() &&
            !snap.getString("signedPreKeySignature").isNullOrBlank() &&
            !snap.getString("kyberPreKeyPublic").isNullOrBlank() &&
            !snap.getString("kyberPreKeySignature").isNullOrBlank() &&
            snap.getLong("registrationId") != null &&
            snap.getLong("deviceId") != null
    }

    /**
     * Checks whether the peer has a usable Signal bundle. When the cached copy
     * is missing or incomplete, performs a fresh async fetch from Firestore
     * before giving up (`forceRefresh` bypasses the cache entirely). This is
     * what lets send/edit recover automatically once the peer's app publishes
     * its keys, instead of failing permanently on a stale cache miss.
     */
    fun hasRemoteBundle(
        targetUid: String,
        firestore: FirebaseFirestore,
        forceRefresh: Boolean = false
    ): Boolean {
        if (targetUid.isBlank()) return false
        return runCatching {
            if (forceRefresh) {
                cachedBundleSnaps.remove(targetUid)
                cachedRemoteVaultPubs.remove(targetUid)
            }
            var snap = fetchPeerBundleCached(targetUid, firestore, if (forceRefresh) 0L else 30_000L)
            if (!isCompleteRemoteBundle(snap)) {
                // Retry once with a cache-bypassing fetch (peer may have just
                // published keys while the old cache entry was empty).
                cachedBundleSnaps.remove(targetUid)
                cachedRemoteVaultPubs.remove(targetUid)
                snap = fetchPeerBundleCached(targetUid, firestore, 0L)
            }
            isCompleteRemoteBundle(snap)
        }.getOrDefault(false)
    }

    private fun resetSessionForPeer(appCtx: Context, myUid: String, targetUid: String) {
        runCatching {
            val s = getOrCreateStore(appCtx, myUid)
            val devId = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_PEER_DEVID_PREFIX}${myUid}_$targetUid")
                ?.toIntOrNull()?.takeIf { isValidDeviceId(it) } ?: 1
            val addr = SignalProtocolAddress(targetUid, devId)
            if (s.containsSession(addr)) s.deleteSession(addr)
            EncryptionHelper.removeEncryptedPref(
                appCtx,
                "${PREF_SESSION_PREFIX}${myUid}_${addr.name}_${addr.deviceId}"
            )
            EncryptionHelper.removeEncryptedPref(
                appCtx,
                "${PREF_BUNDLE_FP_PREFIX}${myUid}_$targetUid"
            )
        }
    }

    suspend fun encryptForUser(
        context: Context,
        myUid: String,
        targetUid: String,
        plainText: String,
        firestore: FirebaseFirestore
    ): Pair<String, Int> = mutex.withLock {
        try {
            encryptForUserLocked(context, myUid, targetUid, plainText, firestore)
        } catch (e: Exception) {
            // Corrupted/stale session state can surface from the native
            // Signal layer as opaque crypto errors (e.g.
            // IllegalBlockSizeException). Reset the peer session and retry
            // once with a fresh PQXDH handshake (latest bundle/keys)
            // instead of failing the send permanently.
            Log.e("CHAT_ERROR", e.message ?: e.toString(), e)
            resetSessionForPeer(context.applicationContext, myUid, targetUid)
            encryptForUserLocked(context, myUid, targetUid, plainText, firestore)
        }
    }

    private suspend fun encryptForUserLocked(
        context: Context,
        myUid: String,
        targetUid: String,
        plainText: String,
        firestore: FirebaseFirestore
    ): Pair<String, Int> {
        val appCtx = context.applicationContext
        val s = getOrCreateStore(appCtx, myUid)

        lastFirestoreRef = firestore
        var snap = fetchPeerBundleCached(targetUid, firestore)
        if (!isCompleteRemoteBundle(snap)) {
            // Async refresh before giving up: peer may have just updated keys.
            cachedBundleSnaps.remove(targetUid)
            cachedRemoteVaultPubs.remove(targetUid)
            snap = fetchPeerBundleCached(targetUid, firestore, 0L)
        }
        if (!isCompleteRemoteBundle(snap)) {
            throw IllegalStateException("Kunci Signal penerima belum tersedia.")
        }
        snap = snap!!
        snap.getString("vaultEcPub")?.takeIf { it.isNotBlank() }?.let {
            cachedRemoteVaultPubs[targetUid] = it
        }

        val regId = (snap.getLong("registrationId") ?: 1L).toInt()
        val targetDevId = (snap.getLong("deviceId") ?: 1L).toInt()
        require(isValidDeviceId(targetDevId)) {
            "Device ID Signal penerima tidak valid. Minta penerima membuka Jayra versi terbaru, lalu kirim ulang pesan ini."
        }
        val targetIdentityB64 = snap.getString("identityKey")
            ?: throw IllegalStateException("Identity key penerima kosong")
        val targetIdentity = IdentityKey(unb64(targetIdentityB64))

        val savedPeerDev = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_PEER_DEVID_PREFIX}${myUid}_$targetUid")?.toIntOrNull()
        val savedTrustedId = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_TRUSTED_ID_PREFIX}${myUid}_$targetUid")

        val addr = SignalProtocolAddress(targetUid, targetDevId)
        loadSessionIfNeeded(appCtx, myUid, s, addr)

        if (savedTrustedId != null && savedTrustedId != targetIdentityB64) {
            // Identity changed since first handshake (peer reinstalled / new
            // device). WhatsApp-style handling: never block or crash the send
            // on a manual trust decision. Reset the dead session, auto-trust
            // the new identity (TOFU) so the re-handshake below uses the
            // latest keys, and flag the change so the caller can drop a
            // non-blocking system notice into the chat (ChatRepository).
            // Runs on the caller's IO dispatcher under the Signal mutex.
            if (s.containsSession(addr)) s.deleteSession(addr)
            EncryptionHelper.removeEncryptedPref(
                appCtx,
                "${PREF_SESSION_PREFIX}${myUid}_${addr.name}_${addr.deviceId}"
            )
            Log.i(
                "JayraSignal",
                "Identity berubah untuk $targetUid; sesi direset & kunci baru dipercaya otomatis (TOFU)"
            )
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_ID_CHANGED_PREFIX}${myUid}_$targetUid", "1")
            s.saveIdentity(addr, targetIdentity)
        }
        if (savedPeerDev != null && isValidDeviceId(savedPeerDev) && savedPeerDev != targetDevId) {
            val oldAddr = SignalProtocolAddress(targetUid, savedPeerDev)
            if (s.containsSession(oldAddr)) s.deleteSession(oldAddr)
        }

        // Session fingerprint: if the peer's published bundle changed (reinstall
        // with restored identity but fresh pre-keys, rotation, new device), the
        // stored session is bound to dead keys. Reset it so this send starts a
        // fresh PQXDH session (PreKey message) instead of WHISPER ciphertext the
        // peer can never decrypt.
        val spkIdSnap = (snap.getLong("signedPreKeyId") ?: 1L).toInt()
        val kpkIdSnap = (snap.getLong("kyberPreKeyId") ?: 1L).toInt()
        // Fingerprint deliberately EXCLUDES the Kyber pre-key id: the recipient
        // rotates Kyber after every PreKey decrypt, so including it reset the
        // sender's session on nearly every direction change and WHISPER
        // messages from the previous session then failed to decrypt
        // ("[Pesan terenkripsi]"). The signed pre-key PUBLIC KEY is included
        // instead of its id so reinstalls that regenerate pre-keys (vault v1)
        // still trigger exactly one reset.
        val bundleFp = bundleFingerprint(
            identityB64 = targetIdentityB64,
            devId = targetDevId,
            registrationId = regId,
            signedPreKeyPublicB64 = snap.getString("signedPreKeyPublic").orEmpty()
        )
        val savedFp = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_BUNDLE_FP_PREFIX}${myUid}_$targetUid")
        if (savedFp != null && savedFp != bundleFp) {
            if (s.containsSession(addr)) s.deleteSession(addr)
            EncryptionHelper.removeEncryptedPref(
                appCtx,
                "${PREF_SESSION_PREFIX}${myUid}_${addr.name}_${addr.deviceId}"
            )
        }

        EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_TRUSTED_ID_PREFIX}${myUid}_$targetUid", targetIdentityB64)
        EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_PEER_DEVID_PREFIX}${myUid}_$targetUid", targetDevId.toString())
        s.saveIdentity(addr, targetIdentity)

        if (!s.containsSession(addr)) {
            val advertisedOpkId = snap.getLong("preKeyId")?.toInt()
            val opkStr = snap.getString("preKeyPublic").orEmpty()
            var opkPub = if (opkStr.isNotBlank()) {
                runCatching { ECPublicKey(unb64(opkStr)) }.getOrNull()
            } else {
                null
            }
            // libsignal PreKeyBundle requires BOTH prekey and prekey_id or
            // NEITHER ("Must supply both or neither of prekey and prekey_id").
            // The old code sent id=Medium.MAX_VALUE with a null public key
            // whenever the peer had no (unclaimed) OPK, failing the send.
            var useOpkId: Int = resolveOneTimePreKeyId(advertisedOpkId, opkPub != null)
            if (useOpkId == PreKeyBundle.NULL_PRE_KEY_ID) opkPub = null
            val opkId = useOpkId

            // Claim the advertised one-time pre-key exactly once (transaction).
            // Previously every new session reused the same OPK, so a second
            // sender's PreKey message failed to decrypt after the first one
            // consumed the private key. If already claimed, establish the PQXDH
            // session without an OPK instead of reusing a burned key.
            if (opkPub != null) {
                val bundleRef = firestore.collection("users").document(targetUid)
                    .collection("signal_keys").document("bundle")
                val claimed = runCatching {
                    Tasks.await(firestore.runTransaction { tx ->
                        val cur = tx.get(bundleRef)
                        val alreadyClaimedBy = cur.getString("opkClaimedBy").orEmpty()
                        val curPreKeyId = (cur.getLong("preKeyId") ?: -1L).toInt()
                        if (cur.exists() && alreadyClaimedBy.isEmpty() && curPreKeyId == opkId) {
                            tx.update(
                                bundleRef,
                                mapOf(
                                    "opkClaimedBy" to myUid,
                                    "opkClaimedAt" to FieldValue.serverTimestamp()
                                )
                            )
                            true
                        } else {
                            false
                        }
                    })
                }.getOrDefault(false)
                if (!claimed) {
                    opkPub = null
                    useOpkId = PreKeyBundle.NULL_PRE_KEY_ID
                }
            }

            // Both-or-neither invariant for the one-time pre-key pair: never
            // pass exactly one of (preKeyId, preKeyPublic) to PreKeyBundle.
            require((useOpkId == PreKeyBundle.NULL_PRE_KEY_ID) == (opkPub == null)) {
                "PreKeyBundle OPK pair inconsistent: preKeyId=$useOpkId, hasPublicKey=${opkPub != null}"
            }

            fun bundleField(name: String): ByteArray = unb64(
                snap.getString(name)?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Bundle Signal penerima tidak lengkap: field '$name' kosong. Minta penerima membuka Jayra versi terbaru agar kunci diterbitkan ulang.")
            )
            val bundle = PreKeyBundle(
                regId,
                targetDevId,
                useOpkId,
                opkPub,
                spkIdSnap,
                ECPublicKey(bundleField("signedPreKeyPublic")),
                bundleField("signedPreKeySignature"),
                targetIdentity,
                kpkIdSnap,
                KEMPublicKey(bundleField("kyberPreKeyPublic")),
                bundleField("kyberPreKeySignature")
            )
            SessionBuilder(s, addr).process(bundle)
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_BUNDLE_FP_PREFIX}${myUid}_$targetUid", bundleFp)
        } else if (savedFp == null) {
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_BUNDLE_FP_PREFIX}${myUid}_$targetUid", bundleFp)
        }

        val cipher = SessionCipher(s, addr)
        val encrypted = cipher.encrypt(plainText.toByteArray(Charsets.UTF_8))
        persistSession(appCtx, myUid, s, addr)
        return Pair(b64(encrypted.serialize()), encrypted.type)
    }

    suspend fun decryptFromUser(
        context: Context,
        myUid: String,
        senderUid: String,
        cipherBase64: String,
        signalType: Int,
        firestore: FirebaseFirestore? = null
    ): String = mutex.withLock {
        val appCtx = context.applicationContext
        val cacheKey = computeDecryptCacheKey(myUid, senderUid, cipherBase64)
        decryptedCache[cacheKey]?.let { return@withLock it }
        EncryptionHelper.getEncryptedPref(appCtx, "${PREF_DEC_CACHE_PREFIX}${myUid}_$cacheKey")
            ?.takeIf { it.isNotEmpty() }
            ?.let { cached ->
                decryptedCache[cacheKey] = cached
                return@withLock cached
            }
        val s = getOrCreateStore(appCtx, myUid)
        val savedPeerDev = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_PEER_DEVID_PREFIX}${myUid}_$senderUid")
            ?.toIntOrNull()?.takeIf { isValidDeviceId(it) }
        var peerDevId = savedPeerDev ?: 1
        // Fetch bundle ONLY if peer deviceId not yet known (or PreKey message has no local session yet)
        if (firestore != null && (savedPeerDev == null || (signalType == CiphertextMessage.PREKEY_TYPE && !s.containsSession(SignalProtocolAddress(senderUid, peerDevId))))) {
            runCatching { fetchPeerBundleCached(senderUid, firestore, maxAgeMs = 120_000L) }
                .getOrNull()?.let { bundleSnap ->
                    if (bundleSnap.exists()) {
                        val devFromBundle = (bundleSnap.getLong("deviceId") ?: 0L).toInt()
                        if (isValidDeviceId(devFromBundle)) {
                            peerDevId = devFromBundle
                            EncryptionHelper.saveEncryptedPref(
                                appCtx,
                                "${PREF_PEER_DEVID_PREFIX}${myUid}_$senderUid",
                                devFromBundle.toString()
                            )
                        }
                    }
                }
        }
        val addr = SignalProtocolAddress(senderUid, peerDevId)
        loadSessionIfNeeded(appCtx, myUid, s, addr)

        val cipher = SessionCipher(s, addr)
        val rawBytes = unb64(cipherBase64)
        val plainBytes = try {
            when (signalType) {
                CiphertextMessage.PREKEY_TYPE -> {
                    val preKeyMsg = PreKeySignalMessage(rawBytes)
                    val peerIdentityB64 = b64(preKeyMsg.identityKey.serialize())
                    val savedTrustedId = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_TRUSTED_ID_PREFIX}${myUid}_$senderUid")
                    if (savedTrustedId != null && savedTrustedId != peerIdentityB64) {
                        // Auto-trust (TOFU) in background: reset the dead
                        // session, store the new identity, flag the change for
                        // a system notice, and decrypt this PreKey message
                        // with the fresh session instead of failing it.
                        EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_ID_CHANGED_PREFIX}${myUid}_$senderUid", "1")
                        if (s.containsSession(addr)) s.deleteSession(addr)
                        EncryptionHelper.removeEncryptedPref(
                            appCtx,
                            "${PREF_SESSION_PREFIX}${myUid}_${addr.name}_${addr.deviceId}"
                        )
                        s.saveIdentity(addr, preKeyMsg.identityKey)
                        EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_TRUSTED_ID_PREFIX}${myUid}_$senderUid", peerIdentityB64)
                    } else if (savedTrustedId == null) {
                        s.saveIdentity(addr, preKeyMsg.identityKey)
                        EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_TRUSTED_ID_PREFIX}${myUid}_$senderUid", peerIdentityB64)
                    }

                    val decrypted = cipher.decrypt(preKeyMsg)

                    // Consume used OPK & rotate Kyber agar tidak dipakai ulang
                    val usedOpkId = preKeyMsg.preKeyId
                    if (usedOpkId.isPresent) {
                        val idVal = usedOpkId.get()
                        runCatching { s.removePreKey(idVal) }.onFailure { Log.e("JayraSignal", "OPK removal failed id=$idVal", it) }
                        EncryptionHelper.removeEncryptedPref(appCtx, "${PREF_PREKEY_PREFIX}${myUid}_$idVal")
                        val activeIds = loadActiveOpkIds(appCtx, myUid).toMutableList()
                        activeIds.remove(idVal)
                        refillOpks(appCtx, myUid, s, activeIds)
                    }
                    rotateKyberKey(appCtx, myUid, s)
                    if (firestore != null) {
                        runCatching { publishBundleInternal(appCtx, myUid, s, firestore) }.onFailure { Log.e("JayraSignal", "Bundle publish failed uid=$myUid", it) }
                    }
                    decrypted
                }
                CiphertextMessage.WHISPER_TYPE -> cipher.decrypt(SignalMessage(rawBytes))
                else -> throw IllegalArgumentException("Tipe Signal tidak dikenal: $signalType")
            }
        } catch (e: UntrustedIdentityException) {
            runCatching {
                EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_ID_CHANGED_PREFIX}${myUid}_$senderUid", "1")
                if (s.containsSession(addr)) s.deleteSession(addr)
                EncryptionHelper.removeEncryptedPref(
                    appCtx,
                    "${PREF_SESSION_PREFIX}${myUid}_${addr.name}_${addr.deviceId}"
                )
                s.saveIdentity(addr, e.untrustedIdentity)
                EncryptionHelper.saveEncryptedPref(
                    appCtx,
                    "${PREF_TRUSTED_ID_PREFIX}${myUid}_$senderUid",
                    b64(e.untrustedIdentity.serialize())
                )
            }
            if (signalType == CiphertextMessage.PREKEY_TYPE) {
                SessionCipher(s, addr).decrypt(PreKeySignalMessage(rawBytes))
            } else {
                throw e
            }
        }

        persistSession(appCtx, myUid, s, addr)
        val plainText = String(plainBytes, Charsets.UTF_8)
        rememberDecryptedPlaintext(appCtx, myUid, cacheKey, plainText)
        plainText
    }
}
