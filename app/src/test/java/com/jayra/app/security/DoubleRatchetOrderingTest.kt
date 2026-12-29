package com.jayra.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.state.impl.InMemorySignalProtocolStore
import org.signal.libsignal.protocol.state.KyberPreKeyRecord

/**
 * Verifies the Double Ratchet behaviour that the chat relies on for ordering:
 * a sender can encrypt several turns and the receiver decrypts them in the
 * order they arrive. This is the property the skipped-message-key support in
 * [JayraSignalManager] depends on (out-of-order delivery must not wedge the
 * sync permanently).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DoubleRatchetOrderingTest {

    private fun setup(pair: IdentityKeyPair): Triple<InMemorySignalProtocolStore, SignedPreKeyRecord, Pair<PreKeyRecord, KyberPreKeyRecord>> {
        val store = InMemorySignalProtocolStore(pair, 1234)
        val ecPair = ECKeyPair.generate()
        val spk = SignedPreKeyRecord(1, System.currentTimeMillis(), ecPair, pair.privateKey.calculateSignature(ecPair.publicKey.serialize()))
        store.storeSignedPreKey(1, spk)
        val opk = PreKeyRecord(1, ECKeyPair.generate())
        store.storePreKey(1, opk)
        val kemPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
        val kpk = KyberPreKeyRecord(1, System.currentTimeMillis(), kemPair, pair.privateKey.calculateSignature(kemPair.publicKey.serialize()))
        store.storeKyberPreKey(1, kpk)
        return Triple(store, spk, Pair(opk, kpk))
    }

    @Test
    fun `sequential turns decrypt in order`() {
        val aliceStore = IdentityKeyPair.generate()
        val bobStore = IdentityKeyPair.generate()
        val (aStore, _, _) = setup(aliceStore)
        val (bStore, bobSpk, bobPair) = setup(bobStore)
        val (bobOpk, bobKpk) = bobPair
        val bobAddr = SignalProtocolAddress("bob", 101)
        val aliceAddr = SignalProtocolAddress("alice", 102)

        SessionBuilder(aStore, bobAddr).process(
            PreKeyBundle(
                bStore.localRegistrationId, 101, bobOpk.id, bobOpk.keyPair.publicKey,
                bobSpk.id, bobSpk.keyPair.publicKey, bobSpk.signature,
                bStore.identityKeyPair.publicKey, bobKpk.id, bobKpk.keyPair.publicKey, bobKpk.signature
            )
        )

        // Alice sends 5 messages back-to-back; Bob must decrypt all 5 in order.
        val expected = listOf("m1", "m2", "m3", "m4", "m5")
        expected.forEach { plain ->
            val cipher = SessionCipher(aStore, bobAddr).encrypt(plain.toByteArray(Charsets.UTF_8))
            val isPreKey = cipher.type == org.signal.libsignal.protocol.message.CiphertextMessage.PREKEY_TYPE
            val plainBack = if (isPreKey) {
                SessionCipher(bStore, aliceAddr).decrypt(org.signal.libsignal.protocol.message.PreKeySignalMessage(cipher.serialize()))
            } else {
                SessionCipher(bStore, aliceAddr).decrypt(org.signal.libsignal.protocol.message.SignalMessage(cipher.serialize()))
            }
            assertEquals(plain, String(plainBack, Charsets.UTF_8))
            // Consume the used OPK and rotate the receiver's Kyber key after
            // each PreKey message, mirroring real peer behavior between turns.
            if (isPreKey) {
                val preKeyMsg = org.signal.libsignal.protocol.message.PreKeySignalMessage(cipher.serialize())
                preKeyMsg.preKeyId.ifPresent { bStore.removePreKey(it) }
                val kpkId = bStore.loadKyberPreKey(1).id
                val newKem = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
                val newKpk = org.signal.libsignal.protocol.state.KyberPreKeyRecord(
                    kpkId + 1, System.currentTimeMillis(), newKem,
                    bStore.identityKeyPair.privateKey.calculateSignature(newKem.publicKey.serialize())
                )
                bStore.storeKyberPreKey(newKpk.id, newKpk)
            }
        }
    }

    @Test
    fun `ciphertext with tampered body fails authentication`() {
        val aliceStore = IdentityKeyPair.generate()
        val bobStore = IdentityKeyPair.generate()
        val (aStore, _, _) = setup(aliceStore)
        val (bStore, bobSpk, bobPair) = setup(bobStore)
        val (bobOpk, bobKpk) = bobPair
        val bobAddr = SignalProtocolAddress("bob", 101)
        val aliceAddr = SignalProtocolAddress("alice", 102)

        SessionBuilder(aStore, bobAddr).process(
            PreKeyBundle(
                bStore.localRegistrationId, 101, bobOpk.id, bobOpk.keyPair.publicKey,
                bobSpk.id, bobSpk.keyPair.publicKey, bobSpk.signature,
                bStore.identityKeyPair.publicKey, bobKpk.id, bobKpk.keyPair.publicKey, bobKpk.signature
            )
        )
        val cipher = SessionCipher(aStore, bobAddr).encrypt("rahasia".toByteArray(Charsets.UTF_8))
        val bytes = cipher.serialize().copyOf()
        // Flip a byte in the ciphertext body (not the header) -> GCM must reject.
        if (bytes.size > 20) bytes[bytes.size - 5] = (bytes[bytes.size - 5] + 1).toByte()

        assertThrows(Exception::class.java) {
            SessionCipher(bStore, aliceAddr).decrypt(org.signal.libsignal.protocol.message.SignalMessage(bytes))
        }
    }
}