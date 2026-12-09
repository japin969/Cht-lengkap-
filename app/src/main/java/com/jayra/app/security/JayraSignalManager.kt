package com.jayra.app.security

import android.content.Context
import android.util.Base64
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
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
import java.security.SecureRandom

object JayraSignalManager {
    private const val DEVICE_ID = 1
    private const val PREF_IDENTITY = "sig_identity_v1"
    private const val PREF_REG_ID = "sig_reg_id_v1"
    private const val PREF_SIGNED_PREKEY = "sig_signed_pk_v1"
    private const val PREF_KYBER_PREKEY = "sig_kyber_pk_v1"
    private const val PREF_PREKEY_PREFIX = "sig_opk_v1_"
    private const val PREF_SESSION_PREFIX = "sig_sess_v1_"

    private val mutex = Mutex()
    @Volatile private var cachedUid: String? = null
    @Volatile private var store: InMemorySignalProtocolStore? = null

    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun unb64(str: String): ByteArray = Base64.decode(str, Base64.NO_WRAP)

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

        // Muat SignedPreKey
        val spkStr = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_SIGNED_PREKEY}_$uid")
        if (spkStr != null) {
            val spk = SignedPreKeyRecord(unb64(spkStr))
            s.storeSignedPreKey(spk.id, spk)
        } else {
            val ecPair = ECKeyPair.generate()
            val sig = identityPair.privateKey.calculateSignature(ecPair.publicKey.serialize())
            val spk = SignedPreKeyRecord(1, System.currentTimeMillis(), ecPair, sig)
            s.storeSignedPreKey(1, spk)
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_SIGNED_PREKEY}_$uid", b64(spk.serialize()))
        }

        // Muat KyberPreKey (PQXDH)
        val kpkStr = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_KYBER_PREKEY}_$uid")
        if (kpkStr != null) {
            val kpk = KyberPreKeyRecord(unb64(kpkStr))
            s.storeKyberPreKey(kpk.id, kpk)
        } else {
            val kemPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
            val sig = identityPair.privateKey.calculateSignature(kemPair.publicKey.serialize())
            val kpk = KyberPreKeyRecord(1, System.currentTimeMillis(), kemPair, sig)
            s.storeKyberPreKey(1, kpk)
            EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_KYBER_PREKEY}_$uid", b64(kpk.serialize()))
        }

        // Muat One-Time PreKey #1..20
        for (id in 1..20) {
            val raw = EncryptionHelper.getEncryptedPref(appCtx, "${PREF_PREKEY_PREFIX}${uid}_$id")
            if (raw != null) {
                s.storePreKey(id, PreKeyRecord(unb64(raw)))
            } else if (spkStr == null) {
                val rec = PreKeyRecord(id, ECKeyPair.generate())
                s.storePreKey(id, rec)
                EncryptionHelper.saveEncryptedPref(appCtx, "${PREF_PREKEY_PREFIX}${uid}_$id", b64(rec.serialize()))
            }
        }

        cachedUid = uid
        store = s
        return s
    }

    private fun loadSessionIfNeeded(context: Context, uid: String, s: InMemorySignalProtocolStore, addr: SignalProtocolAddress) {
        if (s.containsSession(addr)) return
        val raw = EncryptionHelper.getEncryptedPref(context.applicationContext, "${PREF_SESSION_PREFIX}${uid}_${addr.name}")
        if (raw != null) {
            s.storeSession(addr, SessionRecord(unb64(raw)))
        }
    }

    private fun persistSession(context: Context, uid: String, s: InMemorySignalProtocolStore, addr: SignalProtocolAddress) {
        if (s.containsSession(addr)) {
            val rec = s.loadSession(addr)
            EncryptionHelper.saveEncryptedPref(context.applicationContext, "${PREF_SESSION_PREFIX}${uid}_${addr.name}", b64(rec.serialize()))
        }
    }

    suspend fun ensureKeysPublished(context: Context, uid: String, firestore: FirebaseFirestore) {
        if (uid.isBlank() || uid == "user_telegram_me") return
        mutex.withLock {
            val s = getOrCreateStore(context, uid)
            val spk = s.loadSignedPreKey(1)
            val kpk = s.loadKyberPreKey(1)
            val opk = runCatching { s.loadPreKey(1) }.getOrNull()
            val bundle = mapOf(
                "registrationId" to s.localRegistrationId,
                "deviceId" to DEVICE_ID,
                "identityKey" to b64(s.identityKeyPair.publicKey.serialize()),
                "signedPreKeyId" to spk.id,
                "signedPreKeyPublic" to b64(spk.keyPair.publicKey.serialize()),
                "signedPreKeySignature" to b64(spk.signature),
                "kyberPreKeyId" to kpk.id,
                "kyberPreKeyPublic" to b64(kpk.keyPair.publicKey.serialize()),
                "kyberPreKeySignature" to b64(kpk.signature),
                "preKeyId" to (opk?.id ?: 1),
                "preKeyPublic" to (opk?.let { b64(it.keyPair.publicKey.serialize()) } ?: "")
            )
            Tasks.await(
                firestore.collection("users").document(uid)
                    .collection("signal_keys").document("bundle")
                    .set(bundle, SetOptions.merge())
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
        val s = getOrCreateStore(context, myUid)
        val addr = SignalProtocolAddress(targetUid, DEVICE_ID)
        loadSessionIfNeeded(context, myUid, s, addr)

        if (!s.containsSession(addr)) {
            val snap = Tasks.await(
                firestore.collection("users").document(targetUid)
                    .collection("signal_keys").document("bundle").get()
            )
            require(snap.exists()) { "Kunci Signal penerima belum tersedia." }
            val regId = (snap.getLong("registrationId") ?: 1L).toInt()
            val devId = (snap.getLong("deviceId") ?: DEVICE_ID.toLong()).toInt()
            val opkId = (snap.getLong("preKeyId") ?: 1L).toInt()
            val opkStr = snap.getString("preKeyPublic").orEmpty()
            val opkPub = if (opkStr.isNotBlank()) ECPublicKey(unb64(opkStr)) else null
            val bundle = PreKeyBundle(
                regId,
                devId,
                opkId,
                opkPub,
                (snap.getLong("signedPreKeyId") ?: 1L).toInt(),
                ECPublicKey(unb64(snap.getString("signedPreKeyPublic")!!)),
                unb64(snap.getString("signedPreKeySignature")!!),
                IdentityKey(unb64(snap.getString("identityKey")!!)),
                (snap.getLong("kyberPreKeyId") ?: 1L).toInt(),
                KEMPublicKey(unb64(snap.getString("kyberPreKeyPublic")!!)),
                unb64(snap.getString("kyberPreKeySignature")!!)
            )
            SessionBuilder(s, addr).process(bundle)
        }

        val cipher = SessionCipher(s, addr)
        val encrypted = cipher.encrypt(plainText.toByteArray(Charsets.UTF_8))
        persistSession(context, myUid, s, addr)
        Pair(b64(encrypted.serialize()), encrypted.type)
    }

    suspend fun decryptFromUser(
        context: Context,
        myUid: String,
        senderUid: String,
        cipherBase64: String,
        signalType: Int
    ): String = mutex.withLock {
        val s = getOrCreateStore(context, myUid)
        val addr = SignalProtocolAddress(senderUid, DEVICE_ID)
        loadSessionIfNeeded(context, myUid, s, addr)

        val cipher = SessionCipher(s, addr)
        val rawBytes = unb64(cipherBase64)
        val plainBytes = when (signalType) {
            CiphertextMessage.PREKEY_TYPE -> cipher.decrypt(PreKeySignalMessage(rawBytes))
            CiphertextMessage.WHISPER_TYPE -> cipher.decrypt(SignalMessage(rawBytes))
            else -> throw IllegalArgumentException("Tipe Signal tidak dikenal: $signalType")
        }
        persistSession(context, myUid, s, addr)
        String(plainBytes, Charsets.UTF_8)
    }
}
