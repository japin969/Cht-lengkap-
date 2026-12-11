package com.jayra.app.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
import org.signal.libsignal.protocol.message.SignalMessage
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.state.impl.InMemorySignalProtocolStore
import org.signal.libsignal.protocol.util.Medium

/**
 * Vault v2 round-trip + simulated reinstall: a WHISPER message encrypted before
 * the "reinstall" must still decrypt after restoring identity, pre-keys and the
 * live ratchet session from the vault payload. Pre-v2 (identity-only) vaults had
 * no session state, so such messages were lost forever.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SignalVaultRestoreTest {

    private class StoreBundle(
        val store: InMemorySignalProtocolStore,
        val spk: SignedPreKeyRecord,
        val opk: PreKeyRecord,
        val opk2: PreKeyRecord,
        val kpk: KyberPreKeyRecord
    )

    private fun newStore(identity: IdentityKeyPair, regId: Int): StoreBundle {
        val store = InMemorySignalProtocolStore(identity, regId)
        val spkPair = ECKeyPair.generate()
        val spkFixed = SignedPreKeyRecord(
            1, System.currentTimeMillis(), spkPair,
            identity.privateKey.calculateSignature(spkPair.publicKey.serialize())
        )
        store.storeSignedPreKey(1, spkFixed)
        val opk = PreKeyRecord(1, ECKeyPair.generate())
        val opk2 = PreKeyRecord(2, ECKeyPair.generate())
        store.storePreKey(1, opk)
        store.storePreKey(2, opk2)
        val kemPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
        val kpk = KyberPreKeyRecord(
            1, System.currentTimeMillis(), kemPair,
            identity.privateKey.calculateSignature(kemPair.publicKey.serialize())
        )
        store.storeKyberPreKey(1, kpk)
        return StoreBundle(store, spkFixed, opk, opk2, kpk)
    }

    private fun bundleOf(b: StoreBundle, devId: Int, opk: PreKeyRecord) = PreKeyBundle(
        b.store.localRegistrationId,
        devId,
        opk.id,
        opk.keyPair.publicKey,
        b.spk.id,
        b.spk.keyPair.publicKey,
        b.spk.signature,
        b.store.identityKeyPair.publicKey,
        b.kpk.id,
        b.kpk.keyPair.publicKey,
        b.kpk.signature
    )

    @Test
    fun `vault v2 encode decode roundtrip preserves all material`() {
        val data = JayraSignalManager.SignalVaultData(
            identityBytes = byteArrayOf(1, 2, 3, 4),
            signedPreKeys = mapOf(1 to byteArrayOf(9, 9), 2 to byteArrayOf(8)),
            currentSignedPreKeyId = 2,
            kyberPreKeys = mapOf(3 to byteArrayOf(7, 7, 7)),
            currentKyberPreKeyId = 3,
            oneTimePreKeys = mapOf(11 to byteArrayOf(5), 12 to byteArrayOf(6, 6)),
            sessions = mapOf("peer_uid|101" to byteArrayOf(42, 43)),
            trustedIds = mapOf("peer_uid" to "aWRlbnQx"),
            peerDevIds = mapOf("peer_uid" to 101)
        )

        val decoded = JayraSignalManager.decodeVaultV2(
            JayraSignalManager.encodeVaultV2(data).toByteArray(Charsets.UTF_8)
        )

        assertTrue(decoded != null)
        decoded!!
        assertArrayEquals(data.identityBytes, decoded.identityBytes)
        assertEquals(2, decoded.signedPreKeys.size)
        assertArrayEquals(byteArrayOf(9, 9), decoded.signedPreKeys[1])
        assertEquals(2, decoded.currentSignedPreKeyId)
        assertArrayEquals(byteArrayOf(7, 7, 7), decoded.kyberPreKeys[3])
        assertEquals(3, decoded.currentKyberPreKeyId)
        assertEquals(setOf(11, 12), decoded.oneTimePreKeys.keys)
        assertArrayEquals(byteArrayOf(42, 43), decoded.sessions["peer_uid|101"])
        assertEquals("aWRlbnQx", decoded.trustedIds["peer_uid"])
        assertEquals(101, decoded.peerDevIds["peer_uid"])
    }

    @Test
    fun `legacy v1 identity-only bytes are not decoded as v2`() {
        val v1 = IdentityKeyPair.generate().serialize()
        assertNull(JayraSignalManager.decodeVaultV2(v1))
    }

    @Test
    fun testChatIsolationAndSync() {
        // Bob (recipient) and Alice stores with full key material.
        val bobIdentity = IdentityKeyPair.generate()
        val aliceIdentity = IdentityKeyPair.generate()
        val bob = newStore(bobIdentity, 2222)
        val alice = newStore(aliceIdentity, 1111)
        val bobAddr = SignalProtocolAddress("bob_uid", 101)
        val aliceAddr = SignalProtocolAddress("alice_uid", 102)

        // Alice -> Bob first message (PreKey, consumes Bob OPK 1 like the manager does).
        SessionBuilder(alice.store, bobAddr).process(bundleOf(bob, 101, bob.opk))
        val msg1 = SessionCipher(alice.store, bobAddr)
            .encrypt("halo bob".toByteArray(Charsets.UTF_8))
        val plain1 = SessionCipher(bob.store, aliceAddr).decrypt(PreKeySignalMessage(msg1.serialize()))
        assertEquals("halo bob", String(plain1, Charsets.UTF_8))
        bob.store.removePreKey(bob.opk.id)

        // Bob -> Alice establishes the reverse session; Alice -> Bob WHISPER next.
        SessionBuilder(bob.store, aliceAddr).process(bundleOf(alice, 102, alice.opk))
        val msg2 = SessionCipher(bob.store, aliceAddr)
            .encrypt("halo alice".toByteArray(Charsets.UTF_8))
        SessionCipher(alice.store, bobAddr).decrypt(PreKeySignalMessage(msg2.serialize()))

        val msg3Cipher = SessionCipher(alice.store, bobAddr)
            .encrypt("masih bisa dibaca?".toByteArray(Charsets.UTF_8))
        val msg3Bytes = msg3Cipher.serialize()

        // --- Simulate reinstall on a fresh device: only the vault payload survives. ---
        val vaultData = JayraSignalManager.SignalVaultData(
            identityBytes = bobIdentity.serialize(),
            signedPreKeys = mapOf(bob.spk.id to bob.spk.serialize()),
            currentSignedPreKeyId = bob.spk.id,
            kyberPreKeys = mapOf(bob.kpk.id to bob.kpk.serialize()),
            currentKyberPreKeyId = bob.kpk.id,
            oneTimePreKeys = mapOf(bob.opk2.id to bob.opk2.serialize()),
            sessions = mapOf("alice_uid|102" to bob.store.loadSession(aliceAddr).serialize()),
            trustedIds = mapOf("alice_uid" to android.util.Base64.encodeToString(
                aliceIdentity.publicKey.serialize(), android.util.Base64.NO_WRAP)),
            peerDevIds = mapOf("alice_uid" to 102)
        )
        val restored = JayraSignalManager.decodeVaultV2(
            JayraSignalManager.encodeVaultV2(vaultData).toByteArray(Charsets.UTF_8)
        )
        assertTrue(restored != null)

        // Fresh store built from the restored identity (as restoreOrPublishKeys does
        // via prefs), then vault pre-keys + sessions applied.
        val bobRestored = InMemorySignalProtocolStore(
            IdentityKeyPair(restored!!.identityBytes), bob.store.localRegistrationId
        )
        JayraSignalManager.applyVaultToStore(bobRestored, restored)
        assertEquals(
            android.util.Base64.encodeToString(
                bobIdentity.publicKey.serialize(), android.util.Base64.NO_WRAP
            ),
            android.util.Base64.encodeToString(
                bobRestored.identityKeyPair.publicKey.serialize(), android.util.Base64.NO_WRAP
            )
        )

        // The pre-reinstall WHISPER message decrypts with the restored session.
        val plain3 = SessionCipher(bobRestored, aliceAddr).decrypt(SignalMessage(msg3Bytes))
        assertEquals("masih bisa dibaca?", String(plain3, Charsets.UTF_8))

        // And a brand-new session can be established with the restored OPK 2:
        // a fresh Alice store (same identity) processes Bob's restored bundle.
        val aliceFresh = InMemorySignalProtocolStore(aliceIdentity, alice.store.localRegistrationId)
        val bobBundleFromRestored = PreKeyBundle(
            bobRestored.localRegistrationId,
            101,
            bob.opk2.id,
            bob.opk2.keyPair.publicKey,
            bob.spk.id,
            bob.spk.keyPair.publicKey,
            bob.spk.signature,
            bobRestored.identityKeyPair.publicKey,
            bob.kpk.id,
            bob.kpk.keyPair.publicKey,
            bob.kpk.signature
        )
        SessionBuilder(aliceFresh, bobAddr).process(bobBundleFromRestored)
        val msg4 = SessionCipher(aliceFresh, bobAddr)
            .encrypt("setelah reinstall".toByteArray(Charsets.UTF_8))
        val plain4 = SessionCipher(bobRestored, aliceAddr)
            .decrypt(PreKeySignalMessage(msg4.serialize()))
        assertEquals("setelah reinstall", String(plain4, Charsets.UTF_8))
    }

    /**
     * Reinstall nightmare, framed explicitly: exchange messages, wipe ALL local
     * state (stores discarded — the vault payload is the only survivor), rebuild
     * Bob from the vault alone, and prove pre-wipe history decrypts (no
     * "[Pesan tidak dapat didekripsi]") plus a fresh reply round-trip works.
     */
    @Test
    fun testRealWorldReinstallSyncFlow() {
        val bobIdentity = IdentityKeyPair.generate()
        val aliceIdentity = IdentityKeyPair.generate()
        val bob = newStore(bobIdentity, 2222)
        val alice = newStore(aliceIdentity, 1111)
        val bobAddr = SignalProtocolAddress("bob_uid", 101)
        val aliceAddr = SignalProtocolAddress("alice_uid", 102)

        // A -> B, B -> A session establishment.
        SessionBuilder(alice.store, bobAddr).process(bundleOf(bob, 101, bob.opk))
        val m1 = SessionCipher(alice.store, bobAddr).encrypt("pesan sebelum reinstall".toByteArray(Charsets.UTF_8))
        SessionCipher(bob.store, aliceAddr).decrypt(PreKeySignalMessage(m1.serialize()))
        bob.store.removePreKey(bob.opk.id)
        SessionBuilder(bob.store, aliceAddr).process(bundleOf(alice, 102, alice.opk))
        val m2 = SessionCipher(bob.store, aliceAddr).encrypt("balasan sebelum reinstall".toByteArray(Charsets.UTF_8))
        SessionCipher(alice.store, bobAddr).decrypt(PreKeySignalMessage(m2.serialize()))
        // One more WHISPER from A that Bob has NOT read yet when the APK is deleted.
        val m3Bytes = SessionCipher(alice.store, bobAddr)
            .encrypt("pesan terakhir sebelum dihapus".toByteArray(Charsets.UTF_8)).serialize()

        // Capture vault v2 payload (the only thing that survives), then WIPE:
        // original Bob store is discarded entirely below.
        val vaultData = JayraSignalManager.SignalVaultData(
            identityBytes = bobIdentity.serialize(),
            signedPreKeys = mapOf(bob.spk.id to bob.spk.serialize()),
            currentSignedPreKeyId = bob.spk.id,
            kyberPreKeys = mapOf(bob.kpk.id to bob.kpk.serialize()),
            currentKyberPreKeyId = bob.kpk.id,
            oneTimePreKeys = mapOf(bob.opk2.id to bob.opk2.serialize()),
            sessions = mapOf("alice_uid|102" to bob.store.loadSession(aliceAddr).serialize()),
            trustedIds = emptyMap(),
            peerDevIds = mapOf("alice_uid" to 102)
        )
        val vaultPayload = JayraSignalManager.encodeVaultV2(vaultData).toByteArray(Charsets.UTF_8)

        // Control: a fresh store WITHOUT the vault cannot decrypt m3.
        val bobWiped = InMemorySignalProtocolStore(IdentityKeyPair.generate(), 2222)
        var controlFailed = false
        try {
            SessionCipher(bobWiped, aliceAddr).decrypt(SignalMessage(m3Bytes))
        } catch (_: Exception) {
            controlFailed = true
        }
        assertTrue("wiped store without vault must fail to decrypt", controlFailed)

        // Reinstall + login + vault restore.
        val restored = JayraSignalManager.decodeVaultV2(vaultPayload)
        assertTrue(restored != null)
        val bobRestored = InMemorySignalProtocolStore(
            IdentityKeyPair(restored!!.identityBytes), bob.store.localRegistrationId
        )
        JayraSignalManager.applyVaultToStore(bobRestored, restored)

        // Synced-from-server history (m3 ciphertext) decrypts after reinstall.
        val plain3 = SessionCipher(bobRestored, aliceAddr).decrypt(SignalMessage(m3Bytes))
        assertEquals("pesan terakhir sebelum dihapus", String(plain3, Charsets.UTF_8))

        // Bob replies on the restored session; Alice decrypts the WHISPER reply.
        val replyBytes = SessionCipher(bobRestored, aliceAddr)
            .encrypt("sudah reinstall, tetap terbaca".toByteArray(Charsets.UTF_8)).serialize()
        val plainReply = SessionCipher(alice.store, bobAddr).decrypt(SignalMessage(replyBytes))
        assertEquals("sudah reinstall, tetap terbaca", String(plainReply, Charsets.UTF_8))
    }

    /**
     * Regression: deviceId generator previously produced values up to 900_099,
     * but libsignal only accepts 1..Medium.MAX_VALUE (16383) — accounts that drew
     * e.g. 283190 failed every encrypt/decrypt with
     * "protocol address is invalid: <uid>.<deviceId>".
     */
    @Test
    fun testDeviceIdAlwaysValidForLibsignal() {
        val maxDev = JayraSignalManager.MAX_DEVICE_ID
        assertEquals(127, maxDev)
        // The exact out-of-range value from the device bug report must be sanitized.
        val fromInvalid = JayraSignalManager.sanitizeDeviceId(283190)
        assertTrue(fromInvalid in 1..maxDev)
        SignalProtocolAddress("G2fSPeNK89fegE0w5ZryGVRxezH3", fromInvalid)

        // Valid ids are preserved; null/zero/negative/huge all become valid.
        assertEquals(5, JayraSignalManager.sanitizeDeviceId(5))
        assertEquals(maxDev, JayraSignalManager.sanitizeDeviceId(maxDev))
        repeat(200) {
            assertTrue(JayraSignalManager.sanitizeDeviceId(null) in 1..maxDev)
            assertTrue(JayraSignalManager.sanitizeDeviceId(0) in 1..maxDev)
            assertTrue(JayraSignalManager.sanitizeDeviceId(-7) in 1..maxDev)
            assertTrue(JayraSignalManager.sanitizeDeviceId(Int.MAX_VALUE) in 1..maxDev)
        }
        // And every generated value is accepted by libsignal's address validation.
        repeat(50) {
            SignalProtocolAddress("some_uid", JayraSignalManager.sanitizeDeviceId(null))
        }
    }

    @Test
    fun testE2EEKeyIsolation() {
        // Akun A (Alice) encrypts to Bob's bundle. A completely different
        // identity/store (Carol, simulating Account B's keys) must NOT be able
        // to decrypt it: per-account key material is fully isolated.
        val bob = newStore(IdentityKeyPair.generate(), 2222)
        val alice = newStore(IdentityKeyPair.generate(), 1111)
        val carol = newStore(IdentityKeyPair.generate(), 3333)
        val bobAddr = SignalProtocolAddress("bob_uid", 101)
        val aliceAddr = SignalProtocolAddress("alice_uid", 102)
        val carolAddr = SignalProtocolAddress("carol_uid", 103)

        SessionBuilder(alice.store, bobAddr).process(bundleOf(bob, 101, bob.opk))
        val ciphertext = SessionCipher(alice.store, bobAddr)
            .encrypt("hanya untuk bob".toByteArray(Charsets.UTF_8))
        val serialized = ciphertext.serialize()

        // Bob decrypts fine with his own keys.
        val plain = SessionCipher(bob.store, aliceAddr).decrypt(PreKeySignalMessage(serialized))
        assertEquals("hanya untuk bob", String(plain, Charsets.UTF_8))

        // Carol (different account keys) cannot.
        var decrypted: ByteArray? = null
        var failed = false
        try {
            decrypted = SessionCipher(carol.store, aliceAddr).decrypt(PreKeySignalMessage(serialized))
        } catch (_: Exception) {
            failed = true
        }
        assertTrue("cross-account decryption must fail", failed || decrypted == null ||
            String(decrypted, Charsets.UTF_8) != "hanya untuk bob")
    }
}
