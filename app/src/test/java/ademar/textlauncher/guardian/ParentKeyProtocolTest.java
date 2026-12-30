package ademar.textlauncher.guardian;

import org.junit.Before;
import org.junit.Test;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public final class ParentKeyProtocolTest {
    private static final long NOW = 1_800_000_000_000L;
    private byte[] deviceId;
    private KeyPair parent;
    private KeyPair otherParent;
    private ParentKeyProtocol.Challenge challenge;

    @Before
    public void setUp() throws Exception {
        deviceId = new byte[ParentKeyProtocol.DEVICE_ID_LENGTH];
        new SecureRandom().nextBytes(deviceId);
        parent = keyPair("secp256r1");
        otherParent = keyPair("secp256r1");
        challenge = ParentKeyProtocol.createChallenge(
                deviceId, 4L, ParentKeyProtocol.Action.RESET_PARENT_PIN, NOW, new SecureRandom());
    }

    @Test
    public void challengeQrRoundTripsAndPreservesTheExactRequest() {
        ParentKeyProtocol.Challenge decoded =
                ParentKeyProtocol.decodeChallenge(ParentKeyProtocol.encodeChallenge(challenge));
        assertArrayEquals(challenge.getDeviceId(), decoded.getDeviceId());
        assertArrayEquals(challenge.getNonce(), decoded.getNonce());
        assertEquals(challenge.getCounter(), decoded.getCounter());
        assertEquals(challenge.getIssuedAtMillis(), decoded.getIssuedAtMillis());
        assertEquals(challenge.getExpiresAtMillis(), decoded.getExpiresAtMillis());
        assertEquals(challenge.getAction(), decoded.getAction());
    }

    @Test
    public void challengeProvidesTwoHundredSecondsForScreenReaderReview() throws Exception {
        assertEquals(200_000L, ParentKeyProtocol.LIFETIME_MILLIS);
        assertEquals(NOW + 200_000L, challenge.getExpiresAtMillis());

        String approval = ParentKeyProtocol.createApprovalQr(challenge, parent.getPrivate());
        ParentKeyProtocol.Authorization atExpiry = ParentKeyProtocol.authorize(
                approval, challenge, parent.getPublic(),
                challenge.getExpiresAtMillis(), new MemoryReplayGuard());
        assertEquals(ParentKeyProtocol.Action.RESET_PARENT_PIN, atExpiry.getAction());

        ParentKeyProtocol.ReplayGuard freshGuard = new MemoryReplayGuard();
        assertThrows(GeneralSecurityException.class, () ->
                ParentKeyProtocol.authorize(approval, challenge, parent.getPublic(),
                        challenge.getExpiresAtMillis() + 1L, freshGuard));
    }

    @Test
    public void preparedSignatureCanBeCompletedAfterAuthenticationBridge() throws Exception {
        ParentKeyProtocol.PreparedApproval operation =
                ParentKeyProtocol.createApprovalSignatureOperation(challenge, parent.getPrivate());
        String approval = ParentKeyProtocol.completeApprovalQr(
                operation, operation.getSignatureForCryptoObject());
        ParentKeyProtocol.Authorization result = ParentKeyProtocol.authorize(
                approval, challenge, parent.getPublic(), NOW, new MemoryReplayGuard());
        assertEquals(challenge.getAction(), result.getAction());
    }

    @Test
    public void preparedApprovalCanBeCompletedOnlyOnce() throws Exception {
        ParentKeyProtocol.PreparedApproval operation =
                ParentKeyProtocol.createApprovalSignatureOperation(challenge, parent.getPrivate());
        Signature authenticated = operation.getSignatureForCryptoObject();
        ParentKeyProtocol.completeApprovalQr(operation, authenticated);
        assertThrows(GeneralSecurityException.class,
                () -> ParentKeyProtocol.completeApprovalQr(operation, authenticated));
    }

    @Test
    public void validParentSignatureAuthorizesOnlyTheRequestedAction() throws Exception {
        String approval = ParentKeyProtocol.createApprovalQr(challenge, parent.getPrivate());
        ParentKeyProtocol.Authorization result = ParentKeyProtocol.authorize(
                approval, challenge, parent.getPublic(), NOW + 1_000L, new MemoryReplayGuard());
        assertEquals(ParentKeyProtocol.Action.RESET_PARENT_PIN, result.getAction());
        assertEquals(4L, result.getCounter());
        assertArrayEquals(deviceId, result.getDeviceId());
    }

    @Test
    public void identicalApprovalCannotBeConsumedTwice() throws Exception {
        String approval = ParentKeyProtocol.createApprovalQr(challenge, parent.getPrivate());
        MemoryReplayGuard guard = new MemoryReplayGuard();
        ParentKeyProtocol.authorize(approval, challenge, parent.getPublic(), NOW, guard);
        assertThrows(GeneralSecurityException.class, () ->
                ParentKeyProtocol.authorize(approval, challenge, parent.getPublic(), NOW, guard));
    }

    @Test
    public void approvalFromAnotherParentKeyIsRejected() throws Exception {
        String approval = ParentKeyProtocol.createApprovalQr(challenge, otherParent.getPrivate());
        assertThrows(GeneralSecurityException.class, () ->
                ParentKeyProtocol.authorize(approval, challenge, parent.getPublic(),
                        NOW, new MemoryReplayGuard()));
    }

    @Test
    public void approvalForAnotherDeviceIsRejected() throws Exception {
        byte[] otherDevice = deviceId.clone();
        otherDevice[0] ^= 1;
        ParentKeyProtocol.Challenge otherChallenge = ParentKeyProtocol.createChallenge(
                otherDevice, 4L, ParentKeyProtocol.Action.RESET_PARENT_PIN, NOW, new SecureRandom());
        String approval = ParentKeyProtocol.createApprovalQr(challenge, parent.getPrivate());
        assertThrows(GeneralSecurityException.class, () ->
                ParentKeyProtocol.authorize(approval, otherChallenge, parent.getPublic(),
                        NOW, new MemoryReplayGuard()));
    }

    @Test
    public void approvalForAnotherActionIsRejected() throws Exception {
        ParentKeyProtocol.Challenge restoreChallenge = ParentKeyProtocol.createChallenge(
                deviceId, 4L, ParentKeyProtocol.Action.RESTORE_NORMAL_USE, NOW, new SecureRandom());
        String approval = ParentKeyProtocol.createApprovalQr(challenge, parent.getPrivate());
        assertThrows(GeneralSecurityException.class, () ->
                ParentKeyProtocol.authorize(approval, restoreChallenge, parent.getPublic(),
                        NOW, new MemoryReplayGuard()));
    }

    @Test
    public void expiredChallengeIsRejectedBeforeReplayStateChanges() throws Exception {
        String approval = ParentKeyProtocol.createApprovalQr(challenge, parent.getPrivate());
        MemoryReplayGuard guard = new MemoryReplayGuard();
        assertThrows(GeneralSecurityException.class, () ->
                ParentKeyProtocol.authorize(approval, challenge, parent.getPublic(),
                        challenge.getExpiresAtMillis() + 1L, guard));
        assertEquals(0, guard.consumed.size());
    }

    @Test
    public void challengeCannotBeUsedBeforeItsMonotonicIssueTime() throws Exception {
        String approval = ParentKeyProtocol.createApprovalQr(challenge, parent.getPrivate());
        MemoryReplayGuard guard = new MemoryReplayGuard();
        assertThrows(GeneralSecurityException.class, () ->
                ParentKeyProtocol.authorize(approval, challenge, parent.getPublic(),
                        NOW - 1L, guard));
        assertEquals(0, guard.consumed.size());
    }

    @Test
    public void alteredSignatureIsRejected() throws Exception {
        String approval = ParentKeyProtocol.createApprovalQr(challenge, parent.getPrivate());
        int changed = approval.length() - 8;
        char replacement = approval.charAt(changed) == 'A' ? 'B' : 'A';
        String modified = approval.substring(0, changed) + replacement + approval.substring(changed + 1);
        assertThrows(GeneralSecurityException.class, () ->
                ParentKeyProtocol.authorize(modified, challenge, parent.getPublic(),
                        NOW, new MemoryReplayGuard()));
    }

    @Test
    public void wrongChallengePrefixAndMalformedBase64AreRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                ParentKeyProtocol.decodeChallenge("https://example.invalid/" +
                        ParentKeyProtocol.encodeChallenge(challenge)));
        assertThrows(IllegalArgumentException.class, () ->
                ParentKeyProtocol.decodeChallenge("LGPKC1:%%%"));
        assertThrows(IllegalArgumentException.class, () ->
                ParentKeyProtocol.decodeChallenge(ParentKeyProtocol.encodeChallenge(challenge) + "="));
    }

    @Test
    public void challengeDoesNotExposeMutableInternalArrays() {
        byte[] suppliedId = deviceId.clone();
        ParentKeyProtocol.Challenge made = ParentKeyProtocol.createChallenge(
                suppliedId, 5L, ParentKeyProtocol.Action.RESTORE_NORMAL_USE, NOW, new SecureRandom());
        byte[] originalNonce = made.getNonce();
        suppliedId[0] ^= 1;
        byte[] exposed = made.getNonce();
        exposed[0] ^= 1;
        assertArrayEquals(deviceId, made.getDeviceId());
        assertArrayEquals(originalNonce, made.getNonce());
    }

    @Test
    public void oldCounterIsRejectedByReplayGuard() throws Exception {
        MemoryReplayGuard guard = new MemoryReplayGuard();
        ParentKeyProtocol.Challenge newer = ParentKeyProtocol.createChallenge(
                deviceId, 9L, ParentKeyProtocol.Action.RESET_PARENT_PIN, NOW, new SecureRandom());
        String newerApproval = ParentKeyProtocol.createApprovalQr(newer, parent.getPrivate());
        ParentKeyProtocol.authorize(newerApproval, newer, parent.getPublic(), NOW, guard);

        ParentKeyProtocol.Challenge older = ParentKeyProtocol.createChallenge(
                deviceId, 8L, ParentKeyProtocol.Action.RESET_PARENT_PIN, NOW, new SecureRandom());
        String olderApproval = ParentKeyProtocol.createApprovalQr(older, parent.getPrivate());
        assertThrows(GeneralSecurityException.class, () ->
                ParentKeyProtocol.authorize(olderApproval, older, parent.getPublic(), NOW, guard));
    }

    @Test
    public void replayStorageFailureFailsClosed() throws Exception {
        String approval = ParentKeyProtocol.createApprovalQr(challenge, parent.getPrivate());
        ParentKeyProtocol.ReplayGuard failing = (nonce, counter) -> {
            throw new IllegalStateException("simulated disk failure");
        };
        assertThrows(GeneralSecurityException.class, () ->
                ParentKeyProtocol.authorize(approval, challenge, parent.getPublic(), NOW, failing));
    }

    @Test
    public void zeroDeviceIdAndInvalidCounterAreRejected() {
        byte[] zero = new byte[ParentKeyProtocol.DEVICE_ID_LENGTH];
        assertThrows(IllegalArgumentException.class, () ->
                ParentKeyProtocol.createChallenge(zero, 1L,
                        ParentKeyProtocol.Action.RESET_PARENT_PIN, NOW, new SecureRandom()));
        assertThrows(IllegalArgumentException.class, () ->
                ParentKeyProtocol.createChallenge(deviceId, 0L,
                        ParentKeyProtocol.Action.RESET_PARENT_PIN, NOW, new SecureRandom()));
    }

    @Test
    public void authorizationDeviceIdIsDefensivelyCopied() throws Exception {
        String approval = ParentKeyProtocol.createApprovalQr(challenge, parent.getPrivate());
        ParentKeyProtocol.Authorization result = ParentKeyProtocol.authorize(
                approval, challenge, parent.getPublic(), NOW, new MemoryReplayGuard());
        byte[] exposed = result.getDeviceId();
        exposed[0] ^= 1;
        assertArrayEquals(deviceId, result.getDeviceId());
    }

    @Test
    public void nonP256ParentKeyIsRejected() throws Exception {
        KeyPair p384 = keyPair("secp384r1");
        assertThrows(GeneralSecurityException.class, () ->
                ParentKeyProtocol.createApprovalQr(challenge, p384.getPrivate()));
    }

    @Test
    public void unknownVersionActionAndTrailingBytesAreRejected() {
        String encoded = ParentKeyProtocol.encodeChallenge(challenge);
        byte[] payload = java.util.Base64.getUrlDecoder().decode(encoded.substring("LGPKC1:".length()));

        byte[] unknownVersion = payload.clone();
        unknownVersion[5] = 2;
        assertThrows(IllegalArgumentException.class, () ->
                ParentKeyProtocol.decodeChallenge("LGPKC1:" +
                        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(unknownVersion)));

        byte[] unknownAction = payload.clone();
        unknownAction[unknownAction.length - 1] = 99;
        assertThrows(IllegalArgumentException.class, () ->
                ParentKeyProtocol.decodeChallenge("LGPKC1:" +
                        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(unknownAction)));

        byte[] trailing = java.util.Arrays.copyOf(payload, payload.length + 1);
        assertThrows(IllegalArgumentException.class, () ->
                ParentKeyProtocol.decodeChallenge("LGPKC1:" +
                        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(trailing)));
    }

    private static KeyPair keyPair(String curve) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec(curve), new SecureRandom());
        return generator.generateKeyPair();
    }

    private static final class MemoryReplayGuard implements ParentKeyProtocol.ReplayGuard {
        final Set<String> consumed = new HashSet<>();
        long lastCounter = 0L;

        @Override
        public boolean consume(byte[] nonce, long counter) {
            String value = java.util.Base64.getEncoder().encodeToString(nonce);
            if (counter <= lastCounter || !consumed.add(value)) return false;
            lastCounter = counter;
            return true;
        }
    }
}
