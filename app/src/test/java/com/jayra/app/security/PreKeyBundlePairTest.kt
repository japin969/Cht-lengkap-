package com.jayra.app.security

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.state.impl.InMemorySignalProtocolStore
import org.signal.libsignal.protocol.util.Medium

/**
 * Regression tests for the send failure
 * "Must supply both or neither of prekey and prekey_id": when a peer bundle
 * has no usable one-time pre-key, the sender must build the PreKeyBundle
 * with (null, null) — never (Medium.MAX_VALUE, null).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PreKeyBundlePairTest {

    @Test
    fun `resolveOneTimePreKeyId returns id only for a complete pair`() {
        val none = PreKeyBundle.NULL_PRE_KEY_ID
        // Both present and a real id -> keep the pair.
        assertEquals(7, JayraSignalManager.resolveOneTimePreKeyId(7, hasPublicKey = true))
        // Public key without a usable id -> neither (NULL_PRE_KEY_ID sentinel).
        assertEquals(none, JayraSignalManager.resolveOneTimePreKeyId(null, hasPublicKey = true))
        assertEquals(none, JayraSignalManager.resolveOneTimePreKeyId(Medium.MAX_VALUE, hasPublicKey = true))
        // Id without a public key -> neither (this was the crashing case).
        assertEquals(none, JayraSignalManager.resolveOneTimePreKeyId(7, hasPublicKey = false))
        assertEquals(none, JayraSignalManager.resolveOneTimePreKeyId(Medium.MAX_VALUE, hasPublicKey = false))
        assertEquals(none, JayraSignalManager.resolveOneTimePreKeyId(null, hasPublicKey = false))
    }

    private fun newStoreWithKeys(): Triple<InMemorySignalProtocolStore, SignedPreKeyRecord, KyberPreKeyRecord> {
        val idPair = IdentityKeyPair.generate()
        val store = InMemorySignalProtocolStore(idPair, 1234)
        val ecPair = ECKeyPair.generate()
        val spk = SignedPreKeyRecord(1, System.currentTimeMillis(), ecPair, idPair.privateKey.calculateSignature(ecPair.publicKey.serialize()))
        store.storeSignedPreKey(1, spk)
        store.storePreKey(1, PreKeyRecord(1, ECKeyPair.generate()))
        val kemPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
        val kpk = KyberPreKeyRecord(1, System.currentTimeMillis(), kemPair, idPair.privateKey.calculateSignature(kemPair.publicKey.serialize()))
        store.storeKyberPreKey(1, kpk)
        return Triple(store, spk, kpk)
    }

    @Test
    fun `session establishes and roundtrips with neither prekey nor prekey_id`() {
        val (aliceStore, _, _) = newStoreWithKeys()
        val (bobStore, bobSpk, bobKpk) = newStoreWithKeys()
        val bobAddr = SignalProtocolAddress("bob", 101)
        val aliceAddr = SignalProtocolAddress("alice", 102)

        // Bundle WITHOUT a one-time pre-key: (NULL_PRE_KEY_ID, null) — the
        // "neither" representation libsignal expects. The old code sent
        // Medium.MAX_VALUE + null, which libsignal rejects with
        // "Must supply both or neither of prekey and prekey_id".
        val bundle = PreKeyBundle(
            bobStore.localRegistrationId,
            101,
            PreKeyBundle.NULL_PRE_KEY_ID,
            null,
            bobSpk.id,
            bobSpk.keyPair.publicKey,
            bobSpk.signature,
            bobStore.identityKeyPair.publicKey,
            bobKpk.id,
            bobKpk.keyPair.publicKey,
            bobKpk.signature
        )

        SessionBuilder(aliceStore, bobAddr).process(bundle)

        val secret = "halo tanpa opk"
        val cipher = SessionCipher(aliceStore, bobAddr).encrypt(secret.toByteArray(Charsets.UTF_8))
        val plain = SessionCipher(bobStore, aliceAddr).decrypt(PreKeySignalMessage(cipher.serialize()))
        assertEquals(secret, String(plain, Charsets.UTF_8))
    }
}
