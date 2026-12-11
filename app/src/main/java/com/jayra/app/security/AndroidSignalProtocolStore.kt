package com.jayra.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.InvalidKeyIdException
import org.signal.libsignal.protocol.NoSessionException
import org.signal.libsignal.protocol.ReusedBaseKeyException
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.groups.state.SenderKeyRecord
import org.signal.libsignal.protocol.state.IdentityKeyStore
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SessionRecord
import org.signal.libsignal.protocol.state.SignalProtocolStore
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Durable libsignal protocol state.
 *
 * Secret records are serialized by libsignal and encrypted at rest with an Android Keystore
 * AES-GCM key. This class deliberately throws on storage/Keystore failures; it never falls back
 * to plaintext or an in-memory key store.
 */
internal class AndroidSignalProtocolStore(context: Context, accountUid: String) : SignalProtocolStore {
    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS_PREFIX = "JayraSignalProtocolStorageV1"
        private const val PREFS_NAME_PREFIX = "jayra_signal_protocol_v1"
        private const val GCM_TAG_BITS = 128
        private const val LOCAL_CACHE_PREFIX = "jayra-local:v1:"
        private val LOCAL_CACHE_AAD = "jayra-room-cache-v1".toByteArray(Charsets.UTF_8)
    }

    private val accountSuffix = MessageDigest.getInstance("SHA-256")
        .digest(accountUid.toByteArray(Charsets.UTF_8))
        .take(12)
        .joinToString("") { byte -> (byte.toInt() and 0xff).toString(16).padStart(2, '0') }
    private val masterKeyAlias = "$MASTER_KEY_ALIAS_PREFIX-$accountSuffix"
    private val preferences = context.applicationContext.getSharedPreferences(
        "$PREFS_NAME_PREFIX-$accountSuffix",
        Context.MODE_PRIVATE
    )
    private val lock = Any()

    init {
        require(accountUid.isNotBlank()) { "UID akun diperlukan untuk state Signal." }
    }

    private fun masterKey(): SecretKey = synchronized(lock) {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        if (!keyStore.containsAlias(masterKeyAlias)) {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            generator.init(
                KeyGenParameterSpec.Builder(
                    masterKeyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
            generator.generateKey()
        }
        keyStore.getKey(masterKeyAlias, null) as? SecretKey
            ?: throw IllegalStateException("Kunci penyimpanan Signal tidak tersedia di Android Keystore.")
    }

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)

    private fun encryptedRead(name: String): ByteArray? = synchronized(lock) {
        val stored = preferences.getString(name, null) ?: return@synchronized null
        val parts = stored.split('.', limit = 2)
        check(parts.size == 2) { "Format state Signal rusak." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(GCM_TAG_BITS, decode(parts[0])))
        cipher.updateAAD(name.toByteArray(Charsets.UTF_8))
        cipher.doFinal(decode(parts[1]))
    }

    private fun encryptedWrite(name: String, value: ByteArray) = synchronized(lock) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        cipher.updateAAD(name.toByteArray(Charsets.UTF_8))
        val encoded = encode(cipher.iv) + "." + encode(cipher.doFinal(value))
        check(preferences.edit().putString(name, encoded).commit()) {
            "Gagal menyimpan state protokol Signal secara persisten."
        }
    }

    private fun encryptedDelete(name: String) = synchronized(lock) {
        check(preferences.edit().remove(name).commit()) { "Gagal menghapus state protokol Signal." }
    }

    fun readPrivateBlob(name: String): ByteArray? = encryptedRead("blob:$name")
    fun writePrivateBlob(name: String, value: ByteArray) = encryptedWrite("blob:$name", value)
    fun deletePrivateBlob(name: String) = encryptedDelete("blob:$name")

    fun encryptCacheText(value: String): String {
        if (value.startsWith(LOCAL_CACHE_PREFIX)) return value
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        cipher.updateAAD(LOCAL_CACHE_AAD)
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return LOCAL_CACHE_PREFIX + encode(cipher.iv) + ":" + encode(ciphertext)
    }

    fun decryptCacheText(value: String): String {
        if (!value.startsWith(LOCAL_CACHE_PREFIX)) return value
        val payload = value.removePrefix(LOCAL_CACHE_PREFIX).split(':', limit = 2)
        check(payload.size == 2) { "Format cache pesan terenkripsi tidak valid." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(GCM_TAG_BITS, decode(payload[0])))
        cipher.updateAAD(LOCAL_CACHE_AAD)
        return String(cipher.doFinal(decode(payload[1])), Charsets.UTF_8)
    }

    fun getMetaInt(name: String, defaultValue: Int = 0): Int = preferences.getInt("meta:$name", defaultValue)
    fun setMetaInt(name: String, value: Int) {
        check(preferences.edit().putInt("meta:$name", value).commit()) { "Gagal menyimpan metadata Signal." }
    }

    fun getMetaLong(name: String, defaultValue: Long = 0L): Long = preferences.getLong("meta:$name", defaultValue)
    fun setMetaLong(name: String, value: Long) {
        check(preferences.edit().putLong("meta:$name", value).commit()) { "Gagal menyimpan metadata Signal." }
    }

    fun getMetaString(name: String, defaultValue: String = ""): String =
        preferences.getString("meta:" + name, defaultValue) ?: defaultValue

    fun setMetaString(name: String, value: String) {
        check(preferences.edit().putString("meta:" + name, value).commit()) {
            "Gagal menyimpan metadata Signal."
        }
    }

    fun storedPreKeyIds(): List<Int> =
        getMetaString("ec_prekey_ids").split(',').mapNotNull { it.toIntOrNull() }

    private fun persistPreKeyIds(ids: List<Int>) =
        setMetaString("ec_prekey_ids", ids.distinct().joinToString(","))
    private fun encoded(value: String): String =
        Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun addressId(address: SignalProtocolAddress): String = encoded(address.name) + "_" + address.deviceId
    private fun sessionNamePrefix(name: String): String = "session:${encoded(name)}:"
    private fun sessionName(address: SignalProtocolAddress): String = sessionNamePrefix(address.name) + address.deviceId
    private fun trustedIdentityName(address: SignalProtocolAddress): String = "identity:${addressId(address)}"
    private fun preKeyName(id: Int): String = "prekey:ec:$id"
    private fun signedPreKeyName(id: Int): String = "prekey:signed:$id"
    private fun kyberPreKeyName(id: Int): String = "prekey:kyber:$id"

    private fun missingKey(kind: String, id: Int) =
        InvalidKeyIdException("Signal $kind $id tidak ditemukan pada penyimpanan lokal.")

    override fun getIdentityKeyPair(): IdentityKeyPair = synchronized(lock) {
        val serialized = encryptedRead("identity:local")
        if (serialized != null) IdentityKeyPair(serialized) else {
            val generated = IdentityKeyPair.generate()
            encryptedWrite("identity:local", generated.serialize())
            generated
        }
    }

    override fun getLocalRegistrationId(): Int = synchronized(lock) {
        val current = preferences.getInt("meta:registration_id", 0)
        if (current in 1..16380) current else {
            val generated = SecureRandom().nextInt(16380) + 1
            check(preferences.edit().putInt("meta:registration_id", generated).commit()) {
                "Gagal menyimpan registration ID Signal."
            }
            generated
        }
    }

    override fun saveIdentity(
        address: SignalProtocolAddress,
        identityKey: IdentityKey
    ): IdentityKeyStore.IdentityChange = synchronized(lock) {
        val name = trustedIdentityName(address)
        val oldBytes = encryptedRead(name)
        if (oldBytes == null) {
            encryptedWrite(name, identityKey.serialize())
            IdentityKeyStore.IdentityChange.NEW_OR_UNCHANGED
        } else if (IdentityKey(oldBytes) == identityKey) {
            IdentityKeyStore.IdentityChange.NEW_OR_UNCHANGED
        } else {
            // Peer reinstalled (new identity key) or rotated keys. Persist the new key:
            // keeping the stale key here made every later re-handshake fail forever
            // with UntrustedIdentityException. The paired session is reset by
            // SignalE2eeManager when it observes this change.
            encryptedWrite(name, identityKey.serialize())
            IdentityKeyStore.IdentityChange.REPLACED_EXISTING
        }
    }

    override fun isTrustedIdentity(
        address: SignalProtocolAddress,
        identityKey: IdentityKey,
        direction: IdentityKeyStore.Direction
    ): Boolean {
        // Trust-on-first-use with silent rotation: Jayra has no verified-contact
        // workflow yet, and rejecting a replaced key here permanently breaks
        // messaging after a peer reinstalls the app. Device documents are
        // owner-writable only (see firestore.rules), and the safety number API
        // remains available for out-of-band verification.
        return true
    }

    override fun getIdentity(address: SignalProtocolAddress): IdentityKey? =
        encryptedRead(trustedIdentityName(address))?.let(::IdentityKey)

    override fun loadPreKey(preKeyId: Int): PreKeyRecord =
        PreKeyRecord(encryptedRead(preKeyName(preKeyId)) ?: throw missingKey("EC pre-key", preKeyId))

    override fun storePreKey(preKeyId: Int, record: PreKeyRecord) {
        encryptedWrite(preKeyName(preKeyId), record.serialize())
        persistPreKeyIds(storedPreKeyIds() + preKeyId)
    }

    override fun containsPreKey(preKeyId: Int): Boolean = preferences.contains(preKeyName(preKeyId))
    override fun removePreKey(preKeyId: Int) {
        encryptedDelete(preKeyName(preKeyId))
        persistPreKeyIds(storedPreKeyIds().filterNot { it == preKeyId })
    }

    override fun loadSignedPreKey(signedPreKeyId: Int): SignedPreKeyRecord =
        SignedPreKeyRecord(encryptedRead(signedPreKeyName(signedPreKeyId))
            ?: throw missingKey("signed pre-key", signedPreKeyId))

    override fun loadSignedPreKeys(): MutableList<SignedPreKeyRecord> =
        preferences.all.keys.filter { it.startsWith("prekey:signed:") }
            .mapNotNull { key -> key.substringAfterLast(':').toIntOrNull()?.let(::loadSignedPreKey) }
            .toMutableList()

    override fun storeSignedPreKey(signedPreKeyId: Int, record: SignedPreKeyRecord) =
        encryptedWrite(signedPreKeyName(signedPreKeyId), record.serialize())

    override fun containsSignedPreKey(signedPreKeyId: Int): Boolean =
        preferences.contains(signedPreKeyName(signedPreKeyId))

    override fun removeSignedPreKey(signedPreKeyId: Int) = encryptedDelete(signedPreKeyName(signedPreKeyId))

    override fun loadKyberPreKey(kyberPreKeyId: Int): KyberPreKeyRecord =
        KyberPreKeyRecord(encryptedRead(kyberPreKeyName(kyberPreKeyId))
            ?: throw missingKey("Kyber pre-key", kyberPreKeyId))

    override fun loadKyberPreKeys(): MutableList<KyberPreKeyRecord> =
        preferences.all.keys.filter { it.startsWith("prekey:kyber:") }
            .mapNotNull { key -> key.substringAfterLast(':').toIntOrNull()?.let(::loadKyberPreKey) }
            .toMutableList()

    override fun storeKyberPreKey(kyberPreKeyId: Int, record: KyberPreKeyRecord) =
        encryptedWrite(kyberPreKeyName(kyberPreKeyId), record.serialize())

    override fun containsKyberPreKey(kyberPreKeyId: Int): Boolean =
        preferences.contains(kyberPreKeyName(kyberPreKeyId))

    override fun markKyberPreKeyUsed(
        kyberPreKeyId: Int,
        signedPreKeyId: Int,
        baseKey: org.signal.libsignal.protocol.ecc.ECPublicKey
    ) = synchronized(lock) {
        val digest = MessageDigest.getInstance("SHA-256").digest(baseKey.serialize())
        val marker = "used:kyber:$kyberPreKeyId:$signedPreKeyId:${encode(digest)}"
        if (preferences.contains(marker)) throw ReusedBaseKeyException("PQ pre-key tuple sudah pernah dipakai.")
        check(preferences.edit().putBoolean(marker, true).commit()) { "Gagal menyimpan penggunaan PQ pre-key." }
    }

    override fun loadSession(address: SignalProtocolAddress): SessionRecord =
        encryptedRead(sessionName(address))?.let(::SessionRecord) ?: SessionRecord()

    override fun loadExistingSessions(addresses: List<SignalProtocolAddress>): MutableList<SessionRecord> =
        addresses.map { address ->
            encryptedRead(sessionName(address))?.let(::SessionRecord)
                ?: throw NoSessionException(address, "Signal session belum tersedia untuk ${address.name}.")
        }.toMutableList()

    override fun getSubDeviceSessions(name: String): MutableList<Int> {
        val prefix = sessionNamePrefix(name)
        return preferences.all.keys.filter { it.startsWith(prefix) }
            .mapNotNull { it.removePrefix(prefix).toIntOrNull() }
            .filter { deviceId -> containsSession(SignalProtocolAddress(name, deviceId)) }
            .toMutableList()
    }

    override fun storeSession(address: SignalProtocolAddress, record: SessionRecord) =
        encryptedWrite(sessionName(address), record.serialize())

    override fun containsSession(address: SignalProtocolAddress): Boolean {
        // A stored session record is a usable session even before this device has
        // sent on it (receiver chain only, e.g. right after decrypting a peer's
        // first PreKeySignalMessage). Requiring a sender chain made every
        // direction change re-process a fresh PQXDH bundle: burning a one-time
        // pre-key each time and discarding the live ratchet/skipped keys.
        return encryptedRead(sessionName(address)) != null
    }

    override fun deleteSession(address: SignalProtocolAddress) = encryptedDelete(sessionName(address))

    override fun deleteAllSessions(name: String) = synchronized(lock) {
        val prefix = sessionNamePrefix(name)
        val editor = preferences.edit()
        preferences.all.keys.filter { it.startsWith(prefix) }.forEach(editor::remove)
        check(editor.commit()) { "Gagal menghapus Signal sessions." }
    }

    override fun storeSenderKey(
        sender: SignalProtocolAddress,
        distributionId: java.util.UUID,
        record: SenderKeyRecord
    ) = encryptedWrite("sender:${addressId(sender)}:$distributionId", record.serialize())

    override fun loadSenderKey(
        sender: SignalProtocolAddress,
        distributionId: java.util.UUID
    ): SenderKeyRecord? =
        encryptedRead("sender:${addressId(sender)}:$distributionId")?.let(::SenderKeyRecord)
}
