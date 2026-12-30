package ademar.textlauncher.guardian;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECFieldFp;
import java.util.Arrays;
import java.util.Base64;

/**
 * Offline Parent Key challenge/approval wire format and signature verification.
 *
 * Android integration must persist the active challenge and ReplayGuard state.
 * ReplayGuard.consume must atomically commit the nonce and increasing counter before
 * returning true; it must fail closed when durable storage is unavailable.
 */
public final class ParentKeyProtocol {
    public static final int VERSION = 1;
    public static final int DEVICE_ID_LENGTH = 16;
    public static final int NONCE_LENGTH = 32;
    // A longer review window supports slow screen-reader navigation and authentication.
    // The child device's monotonic clock remains authoritative for expiry.
    public static final long LIFETIME_MILLIS = 200_000L;
    private static final int PAYLOAD_LENGTH = 79;
    private static final int MAX_QR_LENGTH = 512;
    private static final byte[] CHALLENGE_MAGIC = {'L', 'G', 'P', 'C'};
    private static final byte[] APPROVAL_MAGIC = {'L', 'G', 'P', 'A'};
    private static final byte[] DOMAIN =
            "LittleGuardian.ParentKey.Approval.v1|".getBytes(StandardCharsets.US_ASCII);
    private static final String CHALLENGE_PREFIX = "LGPKC1:";
    private static final String APPROVAL_PREFIX = "LGPKA1:";

    private ParentKeyProtocol() { }

    public enum Action {
        RESET_PARENT_PIN(1), RESTORE_NORMAL_USE(2);

        private final int id;
        Action(int id) { this.id = id; }

        private static Action fromId(int id) {
            for (Action action : values()) if (action.id == id) return action;
            throw new IllegalArgumentException("Unknown Parent Key action");
        }
    }

    public interface ReplayGuard {
        /**
         * Atomically reject a consumed nonce or non-increasing counter, then durably
         * store both. Return true only after commit. Throw on storage failure.
         */
        boolean consume(byte[] nonce, long counter);
    }

    public static final class Challenge {
        private final byte[] deviceId;
        private final byte[] nonce;
        private final long counter;
        private final long issuedAt;
        private final long expiresAt;
        private final Action action;
        private final byte[] payload;

        private Challenge(byte[] payload, byte[] deviceId, byte[] nonce, long counter,
                          long issuedAt, long expiresAt, Action action) {
            this.payload = payload.clone();
            this.deviceId = deviceId.clone();
            this.nonce = nonce.clone();
            this.counter = counter;
            this.issuedAt = issuedAt;
            this.expiresAt = expiresAt;
            this.action = action;
        }

        public byte[] getDeviceId() { return deviceId.clone(); }
        public byte[] getNonce() { return nonce.clone(); }
        public long getCounter() { return counter; }
        public long getIssuedAtMillis() { return issuedAt; }
        public long getExpiresAtMillis() { return expiresAt; }
        public Action getAction() { return action; }
        private byte[] payload() { return payload.clone(); }
    }

    /** A signature operation bound to one immutable challenge. */
    public static final class PreparedApproval {
        private final Challenge challenge;
        private final Signature signature;
        private boolean completed;

        private PreparedApproval(Challenge challenge, Signature signature) {
            this.challenge = challenge;
            this.signature = signature;
        }

        /** Signature to wrap in AndroidX BiometricPrompt.CryptoObject. */
        public Signature getSignatureForCryptoObject() throws GeneralSecurityException {
            if (completed) {
                throw new GeneralSecurityException("This approval operation has already been completed.");
            }
            return signature;
        }
    }

    public static final class Authorization {
        private final Action action;
        private final byte[] deviceId;
        private final long counter;

        private Authorization(Action action, byte[] deviceId, long counter) {
            this.action = action;
            this.deviceId = deviceId.clone();
            this.counter = counter;
        }

        public Action getAction() { return action; }
        public byte[] getDeviceId() { return deviceId.clone(); }
        public long getCounter() { return counter; }
    }

    public static Challenge createChallenge(byte[] deviceId, long counter, Action action,
                                            long issuedAtMillis, SecureRandom random) {
        requireDeviceId(deviceId);
        if (counter <= 0 || action == null || issuedAtMillis <= 0 || random == null) {
            throw new IllegalArgumentException("Invalid challenge arguments");
        }
        long expiresAt;
        try {
            expiresAt = Math.addExact(issuedAtMillis, LIFETIME_MILLIS);
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("Challenge expiry overflow", overflow);
        }
        byte[] nonce = new byte[NONCE_LENGTH];
        do { random.nextBytes(nonce); } while (allZero(nonce));
        byte[] payload = encodePayload(deviceId, nonce, counter, issuedAtMillis, expiresAt, action);
        return parsePayload(payload);
    }

    public static String encodeChallenge(Challenge challenge) {
        if (challenge == null) throw new IllegalArgumentException("Challenge required");
        return CHALLENGE_PREFIX + b64(challenge.payload());
    }

    public static Challenge decodeChallenge(String qrText) {
        if (qrText == null || !qrText.startsWith(CHALLENGE_PREFIX)
                || qrText.length() > MAX_QR_LENGTH) {
            throw new IllegalArgumentException("Invalid Parent Key challenge QR");
        }
        return parsePayload(decodeCanonical(qrText.substring(CHALLENGE_PREFIX.length())));
    }

    /**
     * Prepare a Signature before biometric authentication and pass it as a CryptoObject.
     * The challenge is retained inside this object so a caller cannot accidentally
     * complete the authenticated operation for a different request.
     */
    public static PreparedApproval createApprovalSignatureOperation(
            Challenge challenge, PrivateKey parentKey) throws GeneralSecurityException {
        if (challenge == null || !isP256(parentKey)) {
            throw new GeneralSecurityException("A P-256 parent private key is required");
        }
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(parentKey);
        return new PreparedApproval(challenge, signer);
    }

    /**
     * Finish the one-use response QR only after BiometricPrompt returns the authenticated
     * Signature. The signed message is supplied after authentication, not before it.
     */
    public static synchronized String completeApprovalQr(
            PreparedApproval prepared, Signature authenticatedSigner)
            throws GeneralSecurityException {
        if (prepared == null || prepared.completed || authenticatedSigner == null
                || authenticatedSigner != prepared.signature) {
            throw new GeneralSecurityException("A fresh, matching authenticated approval operation is required");
        }
        prepared.completed = true;
        authenticatedSigner.update(DOMAIN);
        authenticatedSigner.update(prepared.challenge.payload());
        byte[] signature = authenticatedSigner.sign();
        Challenge challenge = prepared.challenge;
        if (signature.length < 8 || signature.length > 80) {
            throw new GeneralSecurityException("Unexpected ECDSA signature length");
        }
        ByteBuffer envelope = ByteBuffer.allocate(4 + 2 + 2 + PAYLOAD_LENGTH + 2 + signature.length)
                .order(ByteOrder.BIG_ENDIAN);
        envelope.put(APPROVAL_MAGIC).putShort((short) VERSION);
        envelope.putShort((short) PAYLOAD_LENGTH).put(challenge.payload());
        envelope.putShort((short) signature.length).put(signature);
        return APPROVAL_PREFIX + b64(envelope.array());
    }

    /** JVM-test convenience path; production Parent Key uses the authenticated operation above. */
    public static String createApprovalQr(Challenge challenge, PrivateKey parentKey)
            throws GeneralSecurityException {
        PreparedApproval prepared = createApprovalSignatureOperation(challenge, parentKey);
        return completeApprovalQr(prepared, prepared.getSignatureForCryptoObject());
    }

    /**
     * Verify an approval against the exact challenge saved by this child device.
     * The replay guard is committed before an Authorization can be returned.
     */
    public static Authorization authorize(String approvalQr, Challenge expected,
                                          PublicKey pairedParentKey, long nowMillis,
                                          ReplayGuard replayGuard)
            throws GeneralSecurityException {
        if (expected == null || pairedParentKey == null || replayGuard == null) {
            throw new IllegalArgumentException("Challenge, paired key and replay guard required");
        }
        // nowMillis must come from the CHILD device's SystemClock.elapsedRealtime().
        // A wall clock can be changed by the user and must never extend this approval window.
        if (nowMillis <= 0 || nowMillis < expected.issuedAt || nowMillis > expected.expiresAt) {
            throw new GeneralSecurityException("Challenge expired or not yet valid");
        }
        if (!isP256(pairedParentKey)) {
            throw new GeneralSecurityException("Paired key must be EC P-256");
        }
        ParsedApproval parsed = parseApproval(approvalQr);
        if (!java.security.MessageDigest.isEqual(parsed.payload, expected.payload())) {
            throw new GeneralSecurityException("Approval is for another challenge or action");
        }
        Signature verifier = Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(pairedParentKey);
        verifier.update(DOMAIN);
        verifier.update(parsed.payload);
        if (!verifier.verify(parsed.signature)) {
            throw new GeneralSecurityException("Parent Key signature invalid");
        }
        final boolean consumed;
        try {
            consumed = replayGuard.consume(expected.getNonce(), expected.getCounter());
        } catch (RuntimeException storageFailure) {
            throw new GeneralSecurityException("Replay state could not be saved; no action authorised",
                    storageFailure);
        }
        if (!consumed) throw new GeneralSecurityException("Approval already used or counter stale");
        return new Authorization(expected.getAction(), expected.getDeviceId(), expected.getCounter());
    }

    private static byte[] encodePayload(byte[] deviceId, byte[] nonce, long counter,
                                        long issuedAt, long expiresAt, Action action) {
        ByteBuffer b = ByteBuffer.allocate(PAYLOAD_LENGTH).order(ByteOrder.BIG_ENDIAN);
        b.put(CHALLENGE_MAGIC).putShort((short) VERSION).put(deviceId).put(nonce)
                .putLong(counter).putLong(issuedAt).putLong(expiresAt).put((byte) action.id);
        return b.array();
    }

    private static Challenge parsePayload(byte[] payload) {
        if (payload == null || payload.length != PAYLOAD_LENGTH) {
            throw new IllegalArgumentException("Invalid challenge length");
        }
        ByteBuffer b = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN);
        requireMagic(b, CHALLENGE_MAGIC);
        requireVersion(b);
        byte[] device = new byte[DEVICE_ID_LENGTH];
        byte[] nonce = new byte[NONCE_LENGTH];
        b.get(device).get(nonce);
        long counter = b.getLong();
        long issued = b.getLong();
        long expires = b.getLong();
        Action action = Action.fromId(b.get() & 0xff);
        requireDeviceId(device);
        if (allZero(nonce) || counter <= 0 || issued <= 0
                || expires <= issued || expires - issued != LIFETIME_MILLIS) {
            throw new IllegalArgumentException("Invalid challenge fields");
        }
        return new Challenge(payload, device, nonce, counter, issued, expires, action);
    }

    private static ParsedApproval parseApproval(String qr) {
        if (qr == null || !qr.startsWith(APPROVAL_PREFIX) || qr.length() > MAX_QR_LENGTH) {
            throw new IllegalArgumentException("Invalid Parent Key approval QR");
        }
        byte[] bytes = decodeCanonical(qr.substring(APPROVAL_PREFIX.length()));
        if (bytes.length < 4 + 2 + 2 + PAYLOAD_LENGTH + 2 + 8) {
            throw new IllegalArgumentException("Approval QR truncated");
        }
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        requireMagic(b, APPROVAL_MAGIC);
        requireVersion(b);
        int payloadLength = b.getShort() & 0xffff;
        if (payloadLength != PAYLOAD_LENGTH || b.remaining() < payloadLength + 2) {
            throw new IllegalArgumentException("Invalid approval payload length");
        }
        byte[] payload = new byte[payloadLength];
        b.get(payload);
        parsePayload(payload);
        int signatureLength = b.getShort() & 0xffff;
        if (signatureLength < 8 || signatureLength > 80 || b.remaining() != signatureLength) {
            throw new IllegalArgumentException("Invalid ECDSA signature length");
        }
        byte[] signature = new byte[signatureLength];
        b.get(signature);
        return new ParsedApproval(payload, signature);
    }

    private static byte[] decodeCanonical(String value) {
        if (value == null || value.isEmpty() || value.length() > MAX_QR_LENGTH) {
            throw new IllegalArgumentException("QR payload empty or too large");
        }
        final byte[] decoded;
        try {
            decoded = Base64.getUrlDecoder().decode(value);
        } catch (IllegalArgumentException malformed) {
            throw new IllegalArgumentException("Invalid Base64URL payload", malformed);
        }
        if (!b64(decoded).equals(value)) throw new IllegalArgumentException("Non-canonical QR payload");
        return decoded;
    }

    private static String b64(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static void requireMagic(ByteBuffer b, byte[] expected) {
        if (b.remaining() < expected.length || !Arrays.equals(expected, read(b, expected.length))) {
            throw new IllegalArgumentException("Invalid protocol marker");
        }
    }

    private static byte[] read(ByteBuffer b, int length) {
        byte[] result = new byte[length];
        b.get(result);
        return result;
    }

    private static void requireVersion(ByteBuffer b) {
        if (b.remaining() < 2 || (b.getShort() & 0xffff) != VERSION) {
            throw new IllegalArgumentException("Unsupported protocol version");
        }
    }

    private static void requireDeviceId(byte[] value) {
        if (value == null || value.length != DEVICE_ID_LENGTH || allZero(value)) {
            throw new IllegalArgumentException("Device ID must be a random 128-bit value");
        }
    }

    private static boolean allZero(byte[] value) {
        int aggregate = 0;
        for (byte b : value) aggregate |= b;
        return aggregate == 0;
    }

    private static boolean isP256(Key key) throws GeneralSecurityException {
        if (!(key instanceof ECKey)) return false;
        ECParameterSpec actual = ((ECKey) key).getParams();
        if (actual == null) return false;
        AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
        parameters.init(new ECGenParameterSpec("secp256r1"));
        ECParameterSpec expected = parameters.getParameterSpec(ECParameterSpec.class);
        if (!(actual.getCurve().getField() instanceof ECFieldFp)
                || !(expected.getCurve().getField() instanceof ECFieldFp)) return false;
        ECFieldFp a = (ECFieldFp) actual.getCurve().getField();
        ECFieldFp e = (ECFieldFp) expected.getCurve().getField();
        return a.getP().equals(e.getP())
                && actual.getCurve().getA().equals(expected.getCurve().getA())
                && actual.getCurve().getB().equals(expected.getCurve().getB())
                && actual.getGenerator().equals(expected.getGenerator())
                && actual.getOrder().equals(expected.getOrder())
                && actual.getCofactor() == expected.getCofactor();
    }

    private static final class ParsedApproval {
        final byte[] payload;
        final byte[] signature;
        ParsedApproval(byte[] payload, byte[] signature) {
            this.payload = payload;
            this.signature = signature;
        }
    }
}
