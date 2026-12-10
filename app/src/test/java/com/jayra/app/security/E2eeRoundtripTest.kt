package com.jayra.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.UntrustedIdentityException
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SignalMessage
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.state.impl.InMemorySignalProtocolStore

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class E2eeRoundtripTest {

    private fun newStoreWithKeys(): Triple<InMemorySignalProtocolStore, SignedPreKeyRecord, Pair<PreKeyRecord, KyberPreKeyRecord>> {
        val idPair = IdentityKeyPair.generate()
        val store = InMemorySignalProtocolStore(idPair, 1234)
        val ecPair = ECKeyPair.generate()
        val spk = SignedPreKeyRecord(1, System.currentTimeMillis(), ecPair, idPair.privateKey.calculateSignature(ecPair.publicKey.serialize()))
        store.storeSignedPreKey(1, spk)
        val opk = PreKeyRecord(1, ECKeyPair.generate())
        store.storePreKey(1, opk)
        val kemPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
        val kpk = KyberPreKeyRecord(1, System.currentTimeMillis(), kemPair, idPair.privateKey.calculateSignature(kemPair.publicKey.serialize()))
        store.storeKyberPreKey(1, kpk)
        return Triple(store, spk, Pair(opk, kpk))
    }

    @Test
    fun `signal PQXDH roundtrip decrypts and consumes OPK`() {
        val (aliceStore, _, _) = newStoreWithKeys()
        val (bobStore, bobSpk, bobPair) = newStoreWithKeys()
        val (bobOpk, bobKpk) = bobPair

        val bobAddr = SignalProtocolAddress("bob", 101)
        val aliceAddr = SignalProtocolAddress("alice", 102)

        val bobBundle = PreKeyBundle(
            bobStore.localRegistrationId,
            101,
            bobOpk.id,
            bobOpk.keyPair.publicKey,
            bobSpk.id,
            bobSpk.keyPair.publicKey,
            bobSpk.signature,
            bobStore.identityKeyPair.publicKey,
            bobKpk.id,
            bobKpk.keyPair.publicKey,
            bobKpk.signature
        )

        SessionBuilder(aliceStore, bobAddr).process(bobBundle)
        val msg1 = "halo dunia rahasia"
        val cipher1 = SessionCipher(aliceStore, bobAddr).encrypt(msg1.toByteArray(Charsets.UTF_8))

        val preKeyMsg = PreKeySignalMessage(cipher1.serialize())
        val plain1 = SessionCipher(bobStore, aliceAddr).decrypt(preKeyMsg)
        assertEquals(msg1, String(plain1, Charsets.UTF_8))

        // Consume OPK
        if (preKeyMsg.preKeyId.isPresent) {
            bobStore.removePreKey(preKeyMsg.preKeyId.get())
        }
        assertFalse(bobStore.containsPreKey(1))

        // Bob replies to Alice -> completes Double Ratchet turn (WHISPER_TYPE)
        val reply = "halo balik alice"
        val bobCipher = SessionCipher(bobStore, aliceAddr).encrypt(reply.toByteArray(Charsets.UTF_8))
        val plainReply = SessionCipher(aliceStore, bobAddr).decrypt(SignalMessage(bobCipher.serialize()))
        assertEquals(reply, String(plainReply, Charsets.UTF_8))

        // Follow-up Double Ratchet message from Alice -> Bob (now WHISPER_TYPE)
        val msg2 = "pesan kedua"
        val cipher2 = SessionCipher(aliceStore, bobAddr).encrypt(msg2.toByteArray(Charsets.UTF_8))
        val plain2 = SessionCipher(bobStore, aliceAddr).decrypt(SignalMessage(cipher2.serialize()))
        assertEquals(msg2, String(plain2, Charsets.UTF_8))
    }

    @Test
    fun `identity key change throws UntrustedIdentityException instead of auto-trust`() {
        val (aliceStore, _, _) = newStoreWithKeys()
        val (bobStore, bobSpk, bobPair) = newStoreWithKeys()
        val (bobOpk, bobKpk) = bobPair
        val bobAddr = SignalProtocolAddress("bob", 101)

        val bundle1 = PreKeyBundle(
            bobStore.localRegistrationId, 101, bobOpk.id, bobOpk.keyPair.publicKey,
            bobSpk.id, bobSpk.keyPair.publicKey, bobSpk.signature,
            bobStore.identityKeyPair.publicKey, bobKpk.id, bobKpk.keyPair.publicKey, bobKpk.signature
        )
        SessionBuilder(aliceStore, bobAddr).process(bundle1)

        // Attacker / rotated identity tries to replace Bob's bundle
        val (rogueStore, rogueSpk, roguePair) = newStoreWithKeys()
        val (rogueOpk, rogueKpk) = roguePair
        val rogueBundle = PreKeyBundle(
            rogueStore.localRegistrationId, 101, rogueOpk.id, rogueOpk.keyPair.publicKey,
            rogueSpk.id, rogueSpk.keyPair.publicKey, rogueSpk.signature,
            rogueStore.identityKeyPair.publicKey, rogueKpk.id, rogueKpk.keyPair.publicKey, rogueKpk.signature
        )
        assertThrows(UntrustedIdentityException::class.java) {
            SessionBuilder(aliceStore, bobAddr).process(rogueBundle)
        }
    }

    @Test
    fun `encryption helpers reject missing IV or malformed payload without plaintext fallback`() {
        assertThrows(IllegalArgumentException::class.java) {
            EncryptionHelper.decrypt("not-encrypted-plaintext", "")
        }
        assertThrows(IllegalArgumentException::class.java) {
            com.jayra.app.data.EncryptionHelper.decryptString("plain-without-iv-colon")
        }
    }

    @Test
    fun `sender copy and cross-device vault key recovery decrypts after reinstall`() {
        val uidAlice = "uid_alice_001"
        val secretMsg = "Pesan rahasia lintas HP & reinstall APK"

        val (senderCipher, senderIv) = JayraSignalManager.encryptSenderCopy(uidAlice, secretMsg)
        assertEquals(secretMsg, JayraSignalManager.decryptSenderCopy(uidAlice, senderCipher, senderIv))

        val originalPair = IdentityKeyPair.generate()
        val (vaultBlob, vaultIv) = JayraSignalManager.encryptWithAccountKey(uidAlice, originalPair.serialize())

        JayraSignalManager.resetMemoryCache()
        val restoredBytes = JayraSignalManager.decryptWithAccountKey(uidAlice, vaultBlob, vaultIv)
        val restoredPair = IdentityKeyPair(restoredBytes)
        assertEquals(originalPair.publicKey, restoredPair.publicKey)
        assertEquals(secretMsg, JayraSignalManager.decryptSenderCopy(uidAlice, senderCipher, senderIv))
    }

    @Test
    fun `multi account cryptographic isolation prevents cross-account decryption`() {
        val uidAccount1 = "uid_account_1"
        val uidAccount2 = "uid_account_2"
        val privateNote = "Rahasia Akun Pertama"

        val (cipher1, iv1) = JayraSignalManager.encryptSenderCopy(uidAccount1, privateNote)
        assertEquals(privateNote, JayraSignalManager.decryptSenderCopy(uidAccount1, cipher1, iv1))

        assertThrows(Exception::class.java) {
            JayraSignalManager.decryptSenderCopy(uidAccount2, cipher1, iv1)
        }
    }
}
