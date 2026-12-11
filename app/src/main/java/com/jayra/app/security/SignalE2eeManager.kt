package com.jayra.app.security

import android.content.Context
import android.util.Base64
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import org.json.JSONObject
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.kem.KEMPublicKey
import org.signal.libsignal.protocol.message.CiphertextMessage
import org.signal.libsignal.protocol.message.SignalMessage
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import java.security.MessageDigest
import java.security.SecureRandom

internal data class SignalEncryptedPayload(
    val cipherText: String,
    val cipherType: Int,
    val cryptoVersion: Int = 1
)

internal data class DecryptedSignalEnvelope(
    val text: String,
    val replyToId: String?,
    val replyToText: String?,
    val replyToSender: String?
)

/**
 * First Jayra 1:1 integration of libsignal v0.86.5.
 *
 * Local private state is serialized by libsignal then encrypted at rest with the Android Keystore.
 * Firestore contains only public key material, one-time pre-key claims and serialized ciphertext.
 */
class SignalE2eeManager(
    context: Context,
    private val firestore: FirebaseFirestore
) {
    companion object {
        private const val DEVICE_ID = 1
        private const val PROTOCOL_VERSION = 1
        private const val ONE_TIME_PREKEY_TARGET = 20
        private const val ONE_TIME_PREKEY_ROTATE_MS = 7L * 24L * 60L * 60L * 1000L
        private const val SIGNED_PREKEY_ROTATE_MS = 30L * 24L * 60L * 60L * 1000L
        private const val LOCAL_ENVELOPE_VERSION = 1
        private const val MAX_CLAIM_ATTEMPTS = 5
    }

    private val appContext = context.applicationContext
    private val protocolLock = Any()
    private val random = SecureRandom()
    private var activeUid: String = ""
    private var activeStore: AndroidSignalProtocolStore? = null

    private val store: AndroidSignalProtocolStore
        get() = activeStore ?: throw IllegalStateException("State Signal belum diaktifkan untuk akun.")

    private fun activateAccount(uid: String) {
        require(uid.isNotBlank()) { "UID akun diperlukan untuk state Signal." }
        if (activeUid != uid || activeStore == null) {
            activeStore = AndroidSignalProtocolStore(appContext, uid)
            activeUid = uid
        }
    }

    private fun base64(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun unbase64(value: String): ByteArray =
        Base64.decode(value, Base64.NO_WRAP)

    private fun randomPositiveId(): Int = (random.nextInt() and 0x7fffffff).coerceAtLeast(1)

    private fun address(uid: String) = SignalProtocolAddress(uid, DEVICE_ID)

    private fun digest(bytes: ByteArray): String =
        base64(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun envelope(
        text: String,
        replyToId: String?,
        replyToText: String?,
        replyToSender: String?
    ): String {
        val json = JSONObject()
            .put("contentVersion", LOCAL_ENVELOPE_VERSION)
            .put("text", text)
        if (!replyToId.isNullOrBlank()) json.put("replyToId", replyToId)
        if (!replyToText.isNullOrBlank()) json.put("replyToText", replyToText)
        if (!replyToSender.isNullOrBlank()) json.put("replyToSender", replyToSender)
        return json.toString()
    }

    private data class LocalKeys(
        val identity: org.signal.libsignal.protocol.IdentityKeyPair,
        val registrationId: Int,
        val signedPreKey: SignedPreKeyRecord,
        val kyberPreKey: KyberPreKeyRecord
    )

    private fun ensureLocalKeys(): LocalKeys {
        val identity = store.getIdentityKeyPair()
        val registrationId = store.getLocalRegistrationId()
        val now = System.currentTimeMillis()

        var signedId = store.getMetaInt("active_signed_prekey_id")
        val signedAt = store.getMetaLong("active_signed_prekey_created_at")
        if (signedId <= 0 || !store.containsSignedPreKey(signedId) || now - signedAt >= SIGNED_PREKEY_ROTATE_MS) {
            signedId = randomPositiveId()
            val pair = ECKeyPair.generate()
            val signature = identity.privateKey.calculateSignature(pair.publicKey.serialize())
            val record = SignedPreKeyRecord(signedId, now, pair, signature)
            store.storeSignedPreKey(signedId, record)
            store.setMetaInt("active_signed_prekey_id", signedId)
            store.setMetaLong("active_signed_prekey_created_at", now)
        }

        var kyberId = store.getMetaInt("active_kyber_prekey_id")
        val kyberAt = store.getMetaLong("active_kyber_prekey_created_at")
        if (kyberId <= 0 || !store.containsKyberPreKey(kyberId) || now - kyberAt >= SIGNED_PREKEY_ROTATE_MS) {
            kyberId = randomPositiveId()
            val pair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
            val signature = identity.privateKey.calculateSignature(pair.publicKey.serialize())
            val record = KyberPreKeyRecord(kyberId, now, pair, signature)
            store.storeKyberPreKey(kyberId, record)
            store.setMetaInt("active_kyber_prekey_id", kyberId)
            store.setMetaLong("active_kyber_prekey_created_at", now)
        }

        return LocalKeys(
            identity = identity,
            registrationId = registrationId,
            signedPreKey = store.loadSignedPreKey(signedId),
            kyberPreKey = store.loadKyberPreKey(kyberId)
        )
    }

    private fun ensureOneTimePreKeys(uid: String) {
        val collection = firestore.collection("users")
            .document(uid)
            .collection("signalDevices")
            .document(DEVICE_ID.toString())
            .collection("oneTimePreKeys")

        // Replenishment is driven by the *remote unclaimed* pool, not by how many
        // private keys happen to be stored locally. A locally stored key whose
        // public document was already claimed by a sender (possibly for a message
        // that never arrived) is a zombie: counting it kept the pool permanently
        // exhausted, after which every new-session send failed with
        // "Pre-key sekali pakai penerima habis".
        val unclaimedRemoteIds = Tasks.await(
            collection.whereEqualTo("claimedBy", "").get()
        ).documents.mapNotNull { it.id.toIntOrNull() }.toSet()

        val currentIds = store.storedPreKeyIds().filter { store.containsPreKey(it) }.toMutableList()
        val missing = (ONE_TIME_PREKEY_TARGET - unclaimedRemoteIds.size).coerceAtLeast(0)
        repeat(missing) {
            var id = randomPositiveId()
            while (store.containsPreKey(id)) id = randomPositiveId()
            val record = PreKeyRecord(id, ECKeyPair.generate())
            store.storePreKey(id, record)
            currentIds += id
        }

        // Publish local records whose public document is absent, plus records for
        // ids already known unclaimed remotely are skipped by the exists check.
        // Never overwrite an existing document: a claimed pre-key must not become
        // claimable a second time.
        val batch = firestore.batch()
        var writes = 0
        currentIds.distinct().filter { it !in unclaimedRemoteIds }.forEach { id ->
            val ref = collection.document(id.toString())
            val remote = Tasks.await(ref.get())
            if (!remote.exists()) {
                val record = store.loadPreKey(id)
                val publicData = mapOf(
                    "id" to id,
                    "publicKey" to base64(record.keyPair.publicKey.serialize()),
                    "claimedBy" to "",
                    "createdAt" to FieldValue.serverTimestamp()
                )
                batch.set(ref, publicData)
                writes++
            }
        }
        if (writes > 0) Tasks.await(batch.commit())
    }

    /**
     * Call whenever an authenticated user opens the app. It publishes public keys only.
     * A public one-time pre-key is claimable once by an authenticated sender.
     */
    private fun deleteAllOneTimePreKeys(collection: com.google.firebase.firestore.CollectionReference) {
        // Page through the whole pool (claimed documents accumulate forever) and
        // delete it in batches below Firestore's 500-write limit.
        while (true) {
            val page = Tasks.await(collection.limit(400).get()).documents
            if (page.isEmpty()) return
            val batch = firestore.batch()
            page.forEach { batch.delete(it.reference) }
            Tasks.await(batch.commit())
            if (page.size < 400) return
        }
    }

    fun publishOwnDevice(uid: String) = synchronized(protocolLock) {
        activateAccount(uid)
        val keys = ensureLocalKeys()
        val deviceRef = firestore.collection("users")
            .document(uid)
            .collection("signalDevices")
            .document(DEVICE_ID.toString())

        // If the published identity differs from the stored one, this install is
        // not the install that created the current remote pool (fresh install
        // after uninstall, or cleared data). The private halves of that pool are
        // gone, so every unclaimed key in it is a dead key a peer could claim and
        // then fail to decrypt against. Wipe the pool before publishing anew.
        val localIdentityB64 = base64(keys.identity.publicKey.serialize())
        val existingDevice = Tasks.await(deviceRef.get())
        val remoteIdentityB64 = existingDevice.getString("identityKey")
        if (existingDevice.exists() && !remoteIdentityB64.isNullOrBlank() &&
            remoteIdentityB64 != localIdentityB64
        ) {
            deleteAllOneTimePreKeys(
                deviceRef.collection("oneTimePreKeys")
            )
        }

        val publicDevice = mapOf(
            "deviceId" to DEVICE_ID,
            "protocolVersion" to PROTOCOL_VERSION,
            "registrationId" to keys.registrationId,
            "identityKey" to base64(keys.identity.publicKey.serialize()),
            "signedPreKeyId" to keys.signedPreKey.id,
            "signedPreKeyPublic" to base64(keys.signedPreKey.keyPair.publicKey.serialize()),
            "signedPreKeySignature" to base64(keys.signedPreKey.signature),
            "kyberPreKeyId" to keys.kyberPreKey.id,
            "kyberPreKeyPublic" to base64(keys.kyberPreKey.keyPair.publicKey.serialize()),
            "kyberPreKeySignature" to base64(keys.kyberPreKey.signature),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        Tasks.await(deviceRef.set(publicDevice, SetOptions.merge()))
        ensureOneTimePreKeys(uid)
    }

    private data class ClaimedPreKey(
        val id: Int,
        val publicKey: ECPublicKey
    )

    private fun claimOneTimePreKey(recipientUid: String, senderUid: String): ClaimedPreKey {
        val collection = firestore.collection("users")
            .document(recipientUid)
            .collection("signalDevices")
            .document(DEVICE_ID.toString())
            .collection("oneTimePreKeys")

        // Retry on contention: another sender may claim the first candidate between
        // the query and the transaction. Failing the whole send on that race left
        // the message stuck in FAILED and burned a recoverable situation.
        var sawCandidate = false
        for (attempt in 1..MAX_CLAIM_ATTEMPTS) {
            val candidates = Tasks.await(
                collection
                    .whereEqualTo("claimedBy", "")
                    .limit(MAX_CLAIM_ATTEMPTS.toLong())
                    .get()
            ).documents

            val candidate = candidates.firstOrNull()
            if (candidate == null) {
                if (!sawCandidate) {
                    throw IllegalStateException("Pre-key sekali pakai penerima habis. Minta penerima membuka Jayra agar kuncinya diperbarui.")
                }
                continue
            }
            sawCandidate = true

            val claimed = Tasks.await(firestore.runTransaction { transaction ->
                val snapshot = transaction.get(candidate.reference)
                if (!snapshot.exists() || snapshot.getString("claimedBy") != "") {
                    false
                } else {
                    transaction.update(
                        candidate.reference,
                        mapOf(
                            "claimedBy" to senderUid,
                            "claimedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    true
                }
            })
            if (claimed) {
                val id = (candidate.getLong("id") ?: candidate.id.toLongOrNull() ?: 0L).toInt()
                val keyBytes = candidate.getString("publicKey")
                    ?: error("Public one-time pre-key penerima tidak valid.")
                check(id > 0) { "ID pre-key penerima tidak valid." }
                return ClaimedPreKey(id, ECPublicKey(unbase64(keyBytes)))
            }
        }
        throw IllegalStateException("Pre-key penerima terus diklaim perangkat lain. Coba kirim ulang sebentar lagi.")
    }

    private data class RemoteDevice(
        val registrationId: Int,
        val identityKey: IdentityKey,
        val signedPreKeyId: Int,
        val signedPreKey: ECPublicKey,
        val signedPreKeySignature: ByteArray,
        val kyberPreKeyId: Int,
        val kyberPreKey: KEMPublicKey,
        val kyberPreKeySignature: ByteArray
    ) {
        fun toPreKeyBundle(oneTime: ClaimedPreKey): PreKeyBundle = PreKeyBundle(
            registrationId,
            DEVICE_ID,
            oneTime.id,
            oneTime.publicKey,
            signedPreKeyId,
            signedPreKey,
            signedPreKeySignature,
            identityKey,
            kyberPreKeyId,
            kyberPreKey,
            kyberPreKeySignature
        )
    }

    private fun fetchRemoteDevice(recipientUid: String): RemoteDevice {
        val snapshot = Tasks.await(
            firestore.collection("users")
                .document(recipientUid)
                .collection("signalDevices")
                .document(DEVICE_ID.toString())
                .get()
        )
        check(snapshot.exists()) {
            "Perangkat penerima belum menerbitkan kunci Signal. Minta penerima membuka Jayra versi terbaru dan coba lagi."
        }

        val version = (snapshot.getLong("protocolVersion") ?: 0L).toInt()
        check(version == PROTOCOL_VERSION) { "Versi protokol E2EE penerima tidak kompatibel." }

        val registrationId = (snapshot.getLong("registrationId") ?: 0L).toInt()
        val signedPreKeyId = (snapshot.getLong("signedPreKeyId") ?: 0L).toInt()
        val kyberPreKeyId = (snapshot.getLong("kyberPreKeyId") ?: 0L).toInt()
        check(registrationId in 1..16380 && signedPreKeyId > 0 && kyberPreKeyId > 0) {
            "Pre-key Signal penerima tidak valid."
        }

        val identityKey = IdentityKey(unbase64(snapshot.getString("identityKey")
            ?: error("Identity key penerima tidak ditemukan.")))
        val signedPreKey = ECPublicKey(unbase64(snapshot.getString("signedPreKeyPublic")
            ?: error("Signed pre-key penerima tidak ditemukan.")))
        val signedPreKeySignature = unbase64(snapshot.getString("signedPreKeySignature")
            ?: error("Tanda tangan signed pre-key penerima tidak ditemukan."))
        val kyberPreKey = KEMPublicKey(unbase64(snapshot.getString("kyberPreKeyPublic")
            ?: error("Kyber pre-key penerima tidak ditemukan.")))
        val kyberPreKeySignature = unbase64(snapshot.getString("kyberPreKeySignature")
            ?: error("Tanda tangan Kyber pre-key penerima tidak ditemukan."))

        // Validate the public bundle before consuming a one-time pre-key.
        // SessionBuilder performs the protocol's own checks too; this early check prevents
        // a malformed or substituted directory record from burning an OTK.
        check(identityKey.publicKey.verifySignature(signedPreKey.serialize(), signedPreKeySignature)) {
            "Tanda tangan signed pre-key penerima tidak valid."
        }
        check(identityKey.publicKey.verifySignature(kyberPreKey.serialize(), kyberPreKeySignature)) {
            "Tanda tangan Kyber pre-key penerima tidak valid."
        }

        return RemoteDevice(
            registrationId,
            identityKey,
            signedPreKeyId,
            signedPreKey,
            signedPreKeySignature,
            kyberPreKeyId,
            kyberPreKey,
            kyberPreKeySignature
        )
    }

    private data class PendingCiphertext(
        val recipientId: String,
        val plaintextDigest: String,
        val cipherText: String,
        val cipherType: Int
    )

    private fun pendingKey(messageId: String) = "pending:$messageId"
    private fun decryptedKey(messageId: String) = "decrypted:$messageId"

    private fun readPending(messageId: String): PendingCiphertext? {
        val bytes = store.readPrivateBlob(pendingKey(messageId)) ?: return null
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        return PendingCiphertext(
            recipientId = json.getString("recipientId"),
            plaintextDigest = json.getString("plaintextDigest"),
            cipherText = json.getString("cipherText"),
            cipherType = json.getInt("cipherType")
        )
    }

    private fun writePending(messageId: String, value: PendingCiphertext) {
        val json = JSONObject()
            .put("recipientId", value.recipientId)
            .put("plaintextDigest", value.plaintextDigest)
            .put("cipherText", value.cipherText)
            .put("cipherType", value.cipherType)
        store.writePrivateBlob(pendingKey(messageId), json.toString().toByteArray(Charsets.UTF_8))
    }

    internal fun encryptPrivateMessage(
        messageId: String,
        senderUid: String,
        recipientUid: String,
        text: String,
        replyToId: String?,
        replyToText: String?,
        replyToSender: String?
    ): SignalEncryptedPayload = synchronized(protocolLock) {
        activateAccount(senderUid)
        require(messageId.isNotBlank() && senderUid.isNotBlank() && recipientUid.isNotBlank()) {
            "Identitas pesan atau akun kosong."
        }
        require(senderUid != recipientUid) { "Chat pribadi harus memiliki dua akun berbeda." }

        val plaintext = envelope(text, replyToId, replyToText, replyToSender)
        val plaintextDigest = digest(plaintext.toByteArray(Charsets.UTF_8))
        val pending = readPending(messageId)
        if (pending != null) {
            check(pending.recipientId == recipientUid && pending.plaintextDigest == plaintextDigest) {
                "Isi atau penerima pesan tertunda berubah. Kirim sebagai pesan baru untuk menjaga ratchet."
            }
            return@synchronized SignalEncryptedPayload(
                pending.cipherText,
                pending.cipherType,
                PROTOCOL_VERSION
            )
        }

        val remoteAddress = address(recipientUid)
        // Always read the peer's current device document first. If the peer
        // reinstalled the app (new identity key) the stored session is bound to
        // dead keys and every further ciphertext would be unreadable garbage on
        // their side, so reset it and re-handshake from the fresh bundle.
        val remoteDevice = fetchRemoteDevice(recipientUid)
        val trustedIdentity = store.getIdentity(remoteAddress)
        if (trustedIdentity != null && trustedIdentity != remoteDevice.identityKey) {
            store.deleteSession(remoteAddress)
        }
        if (!store.containsSession(remoteAddress)) {
            val bundle = remoteDevice.toPreKeyBundle(claimOneTimePreKey(recipientUid, senderUid))
            SessionBuilder(store, remoteAddress).process(bundle)
        }

        val ciphertext = SessionCipher(store, remoteAddress)
            .encrypt(plaintext.toByteArray(Charsets.UTF_8))
        val result = SignalEncryptedPayload(
            cipherText = base64(ciphertext.serialize()),
            cipherType = ciphertext.type,
            cryptoVersion = PROTOCOL_VERSION
        )
        // Persist ciphertext before network I/O. Retry must reuse it, never advance the ratchet twice.
        writePending(
            messageId,
            PendingCiphertext(recipientUid, plaintextDigest, result.cipherText, result.cipherType)
        )
        result
    }

    fun markMessageDelivered(accountUid: String, messageId: String) = synchronized(protocolLock) {
        activateAccount(accountUid)
        store.deletePrivateBlob(pendingKey(messageId))
    }

    internal fun decryptPrivateMessage(
        messageId: String,
        localUid: String,
        senderUid: String,
        cipherText: String,
        cipherType: Int
    ): DecryptedSignalEnvelope = synchronized(protocolLock) {
        activateAccount(localUid)
        require(messageId.isNotBlank() && localUid.isNotBlank() && senderUid.isNotBlank()) {
            "Identitas pesan atau akun E2EE tidak valid."
        }
        require(localUid != senderUid) { "Ciphertext dari akun sendiri tidak perlu diproses sebagai pesan masuk." }

        val serialized = unbase64(cipherText)
        val ciphertextDigest = digest(serialized)
        val cachedBytes = store.readPrivateBlob(decryptedKey(messageId))
        if (cachedBytes != null) {
            val cached = JSONObject(String(cachedBytes, Charsets.UTF_8))
            if (cached.optString("ciphertextDigest") == ciphertextDigest) {
                // Retry a previous best-effort pre-key replenishment even when the plaintext
                // envelope is already cached and the ratchet must not be advanced again.
                val remainingPreKeys = store.storedPreKeyIds().count { store.containsPreKey(it) }
                if (remainingPreKeys < ONE_TIME_PREKEY_TARGET) {
                    ensureOneTimePreKeys(localUid)
                }
                return@synchronized decodeEnvelope(cached.getJSONObject("envelope"))
            }
        }

        val remoteAddress = address(senderUid)
        val cipher = SessionCipher(store, remoteAddress)
        val plaintext = when (cipherType) {
            CiphertextMessage.PREKEY_TYPE ->
                cipher.decrypt(PreKeySignalMessage(serialized))
            CiphertextMessage.WHISPER_TYPE ->
                cipher.decrypt(SignalMessage(serialized))
            else -> throw IllegalArgumentException("Tipe ciphertext Signal tidak didukung: $cipherType")
        }

        val json = JSONObject(String(plaintext, Charsets.UTF_8))
        check(json.optInt("contentVersion", -1) == LOCAL_ENVELOPE_VERSION) {
            "Format pesan E2EE tidak dikenal."
        }
        val envelope = JSONObject()
            .put("text", json.getString("text"))
        listOf("replyToId", "replyToText", "replyToSender").forEach { key ->
            if (json.has(key)) envelope.put(key, json.opt(key))
        }
        val cache = JSONObject()
            .put("ciphertextDigest", ciphertextDigest)
            .put("envelope", envelope)
        store.writePrivateBlob(decryptedKey(messageId), cache.toString().toByteArray(Charsets.UTF_8))

        // A successful PreKeySignalMessage decrypt consumes the local one-time EC pre-key.
        // Replenish based on the remote unclaimed pool (ensureOneTimePreKeys decides);
        // a local stored-count gate missed zombie keys claimed for lost messages.
        if (cipherType == CiphertextMessage.PREKEY_TYPE) {
            ensureOneTimePreKeys(localUid)
        } else {
            val remainingPreKeys = store.storedPreKeyIds().count { store.containsPreKey(it) }
            if (remainingPreKeys < ONE_TIME_PREKEY_TARGET) {
                ensureOneTimePreKeys(localUid)
            }
        }
        decodeEnvelope(envelope)
    }

    private fun decodeEnvelope(json: JSONObject): DecryptedSignalEnvelope =
        DecryptedSignalEnvelope(
            text = json.getString("text"),
            replyToId = json.optString("replyToId").takeIf { it.isNotBlank() },
            replyToText = json.optString("replyToText").takeIf { it.isNotBlank() },
            replyToSender = json.optString("replyToSender").takeIf { it.isNotBlank() }
        )

    fun safetyNumber(localUid: String, remoteUid: String): String = synchronized(protocolLock) {
        activateAccount(localUid)
        require(localUid.isNotBlank() && remoteUid.isNotBlank() && localUid != remoteUid)
        val remoteIdentity = store.getIdentity(address(remoteUid))
            ?: throw IllegalStateException("Identitas lawan chat belum tersimpan. Buka chat setelah pertukaran kunci.")
        org.signal.libsignal.protocol.fingerprint.NumericFingerprintGenerator(5200)
            .createFor(
                1,
                localUid.toByteArray(Charsets.UTF_8),
                store.getIdentityKeyPair().publicKey,
                remoteUid.toByteArray(Charsets.UTF_8),
                remoteIdentity
            )
            .displayableFingerprint
            .displayText
    }

    fun encryptLocalCache(accountUid: String, value: String): String = synchronized(protocolLock) {
        activateAccount(accountUid)
        store.encryptCacheText(value)
    }

    fun decryptLocalCache(accountUid: String, value: String): String = synchronized(protocolLock) {
        activateAccount(accountUid)
        store.decryptCacheText(value)
    }
}
