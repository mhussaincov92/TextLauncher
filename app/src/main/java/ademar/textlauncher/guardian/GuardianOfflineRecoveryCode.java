package ademar.textlauncher.guardian;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Generates and verifies high-entropy, action-scoped offline recovery codes.
 *
 * This is a cryptographic format/helper only. It is NOT a one-use store and does
 * not authorise an action by itself. Production callers must atomically consume
 * the matching Credential in durable child-device storage before taking any
 * recovery action. Storage failure, a duplicate use, or a concurrent use must
 * fail closed. Never log or persist the clear-text code.
 */
public final class GuardianOfflineRecoveryCode {
    private static final char[] ALPHABET =
            "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final int RANDOM_BYTES = 20; // 160 bits of entropy.
    private static final int BODY_LENGTH = 32;   // 160 bits encoded as Base32.
    private static final int SALT_LENGTH = 16;
    private static final int VERIFIER_LENGTH = 32;
    private static final String CHECK_DOMAIN =
            "LittleGuardian.OfflineRecoveryCode.Check.v1|";
    private static final String VERIFY_DOMAIN =
            "LittleGuardian.OfflineRecoveryCode.Verify.v1|";

    public enum Action {
        RESET_PARENT_PIN("LGRP1"),
        RESTORE_NORMAL_USE("LGRU1");

        private final String prefix;

        Action(String prefix) {
            this.prefix = prefix;
        }

        public String getPrefix() {
            return prefix;
        }
    }

    /**
     * A code is returned to the caller once. The caller must show it to the
     * parent exactly once, then discard it. The Credential contains no code.
     */
    public static final class IssuedCode {
        private String clearTextCode;
        private final Credential credential;

        private IssuedCode(String clearTextCode, Credential credential) {
            this.clearTextCode = clearTextCode;
            this.credential = credential;
        }

        /**
         * Returns the printable code once, then clears this object's reference.
         * A second call returns null. The caller must not put the returned String
         * in logs, analytics, QR screenshots, cloud sync or ordinary backups.
         */
        public synchronized String takeCodeForDisplay() {
            String result = clearTextCode;
            clearTextCode = null;
            return result;
        }

        public Credential getCredential() {
            return credential;
        }

        @Override
        public synchronized String toString() {
            return "IssuedCode{action=" + credential.action + ", code=[REDACTED]}";
        }
    }

    /**
     * Safe-to-persist verifier material. It stores an action, random salt and
     * SHA-256 verifier, never the recoverable code. Arrays are defensively copied.
     */
    public static final class Credential {
        private final Action action;
        private final byte[] salt;
        private final byte[] verifier;

        private Credential(Action action, byte[] salt, byte[] verifier) {
            if (action == null || salt == null || salt.length != SALT_LENGTH
                    || verifier == null || verifier.length != VERIFIER_LENGTH) {
                throw new IllegalArgumentException("Invalid offline recovery credential");
            }
            this.action = action;
            this.salt = salt.clone();
            this.verifier = verifier.clone();
        }

        /**
         * Reconstructs verifier material read from durable storage. Call only
         * after the storage layer has validated its record format and version.
         */
        public static Credential fromStored(Action action, byte[] salt, byte[] verifier) {
            return new Credential(action, salt, verifier);
        }

        public Action getAction() {
            return action;
        }

        public byte[] getSalt() {
            return salt.clone();
        }

        public byte[] getVerifier() {
            return verifier.clone();
        }

        @Override
        public String toString() {
            return "Credential{action=" + action + ", salt=[REDACTED], verifier=[REDACTED]}";
        }
    }

    private GuardianOfflineRecoveryCode() { }

    public static IssuedCode issue(Action action) {
        return issue(action, new SecureRandom());
    }

    /** The SecureRandom overload permits tests to supply an isolated generator. */
    public static IssuedCode issue(Action action, SecureRandom random) {
        if (action == null || random == null) {
            throw new IllegalArgumentException("Recovery action and secure random source are required");
        }

        byte[] secret = new byte[RANDOM_BYTES];
        byte[] salt = new byte[SALT_LENGTH];
        random.nextBytes(secret);
        random.nextBytes(salt);

        String body = encodeBase32(secret);
        String checksum = checksum(action, body);
        String printable = format(action, body, checksum);
        byte[] verifier = deriveVerifier(action, salt, body);
        Credential credential = new Credential(action, salt, verifier);

        // Drop local copies as soon as the object holding the one display string exists.
        Arrays.fill(secret, (byte) 0);
        Arrays.fill(salt, (byte) 0);
        Arrays.fill(verifier, (byte) 0);
        return new IssuedCode(printable, credential);
    }

    /**
     * Verifies syntax, checksum, action scope and salted verifier. This method
     * does not consume the code; only the durable store can provide one-use
     * semantics. Do not run a recovery action based on this result alone.
     */
    public static boolean matches(
            Credential credential, Action requestedAction, String candidate) {
        if (credential == null || requestedAction == null || candidate == null
                || credential.action != requestedAction) {
            return false;
        }

        String compact = normalise(candidate);
        if (compact == null) return false;

        String prefix = requestedAction.prefix;
        if (compact.length() != prefix.length() + BODY_LENGTH + 2
                || !compact.startsWith(prefix)) {
            return false;
        }

        String body = compact.substring(prefix.length(), prefix.length() + BODY_LENGTH);
        String suppliedChecksum = compact.substring(prefix.length() + BODY_LENGTH);
        if (!isBase32(body) || !isBase32(suppliedChecksum)) return false;

        String expectedChecksum = checksum(requestedAction, body);
        if (!constantTimeAsciiEquals(expectedChecksum, suppliedChecksum)) return false;

        byte[] expected = credential.verifier;
        byte[] actual = deriveVerifier(requestedAction, credential.salt, body);
        try {
            return MessageDigest.isEqual(expected, actual);
        } finally {
            Arrays.fill(actual, (byte) 0);
        }
    }

    private static String normalise(String candidate) {
        StringBuilder compact = new StringBuilder(candidate.length());
        for (int i = 0; i < candidate.length(); i++) {
            char raw = candidate.charAt(i);
            if (raw == '-' || raw == ' ' || raw == '\t'
                    || raw == '\r' || raw == '\n') {
                continue;
            }
            // Reject non-ASCII BEFORE case conversion so Unicode lookalikes
            // cannot fold into a valid ASCII recovery character.
            if (raw > 0x7f) return null;
            char value = raw >= 'a' && raw <= 'z' ? (char) (raw - ('a' - 'A')) : raw;
            compact.append(value);
        }
        return compact.toString();
    }

    private static boolean isBase32(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (indexOf(value.charAt(i)) < 0) return false;
        }
        return true;
    }

    private static int indexOf(char value) {
        for (int i = 0; i < ALPHABET.length; i++) {
            if (ALPHABET[i] == value) return i;
        }
        return -1;
    }

    private static String encodeBase32(byte[] bytes) {
        StringBuilder result = new StringBuilder((bytes.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte value : bytes) {
            buffer = (buffer << 8) | (value & 0xff);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                bitsLeft -= 5;
                result.append(ALPHABET[(buffer >>> bitsLeft) & 0x1f]);
            }
        }
        if (bitsLeft > 0) {
            result.append(ALPHABET[(buffer << (5 - bitsLeft)) & 0x1f]);
        }
        if (result.length() != BODY_LENGTH) {
            throw new IllegalStateException("Unexpected offline recovery code length");
        }
        return result.toString();
    }

    private static String checksum(Action action, String body) {
        MessageDigest digest = sha256();
        digest.update(CHECK_DOMAIN.getBytes(StandardCharsets.US_ASCII));
        digest.update(action.prefix.getBytes(StandardCharsets.US_ASCII));
        digest.update((byte) 0);
        digest.update(body.getBytes(StandardCharsets.US_ASCII));
        byte[] hash = digest.digest();
        // A two-character (10-bit) checksum catches common transcription errors.
        int first = (hash[0] & 0xff) >>> 3;
        int second = ((hash[0] & 0x07) << 2) | ((hash[1] & 0xff) >>> 6);
        Arrays.fill(hash, (byte) 0);
        return new String(new char[]{ALPHABET[first], ALPHABET[second]});
    }

    private static String format(Action action, String body, String checksum) {
        StringBuilder result = new StringBuilder();
        result.append(action.prefix).append('-');
        for (int i = 0; i < body.length(); i++) {
            if (i > 0 && i % 4 == 0) result.append('-');
            result.append(body.charAt(i));
        }
        result.append('-').append(checksum);
        return result.toString();
    }

    private static byte[] deriveVerifier(Action action, byte[] salt, String body) {
        MessageDigest digest = sha256();
        digest.update(VERIFY_DOMAIN.getBytes(StandardCharsets.US_ASCII));
        digest.update(action.prefix.getBytes(StandardCharsets.US_ASCII));
        digest.update((byte) 0);
        digest.update(salt);
        digest.update((byte) 0);
        digest.update(body.getBytes(StandardCharsets.US_ASCII));
        return digest.digest();
    }

    private static boolean constantTimeAsciiEquals(String left, String right) {
        return MessageDigest.isEqual(
                left.getBytes(StandardCharsets.US_ASCII),
                right.getBytes(StandardCharsets.US_ASCII));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }
}
