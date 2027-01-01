package ademar.textlauncher.guardian;

import org.junit.Test;

import java.security.SecureRandom;
import java.util.Locale;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertThrows;

public final class GuardianOfflineRecoveryCodeTest {
    @Test
    public void generatedCodeVerifiesOnlyForItsRequestedAction() {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                GuardianOfflineRecoveryCode.issue(
                        GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        String code = issued.takeCodeForDisplay();

        assertNotNull(code);
        assertEquals("LGRP1-", code.substring(0, 6));
        assertEquals(48, code.length());
        assertTrue(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                code));
        assertFalse(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE,
                code));
    }

    @Test
    public void restorationCodesHaveASeparatePrefixAndActionScope() {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                GuardianOfflineRecoveryCode.issue(
                        GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE);
        String code = issued.takeCodeForDisplay();

        assertTrue(code.startsWith("LGRU1-"));
        assertTrue(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE,
                code));
        assertFalse(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                code));
    }

    @Test
    public void lowerCaseAndNormalVisualSeparatorsAreAccepted() {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                GuardianOfflineRecoveryCode.issue(
                        GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        String code = issued.takeCodeForDisplay().toLowerCase(Locale.ROOT).replace("-", " - ");

        assertTrue(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                code));
    }

    @Test
    public void alteredBodyOrChecksumIsRejected() {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                GuardianOfflineRecoveryCode.issue(
                        GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        String code = issued.takeCodeForDisplay();
        String compact = code.replace("-", "");

        char replacement = compact.charAt(7) == 'A' ? 'B' : 'A';
        String alteredBody = compact.substring(0, 7) + replacement + compact.substring(8);
        String alteredChecksum = compact.substring(0, compact.length() - 1)
                + (compact.endsWith("A") ? "B" : "A");

        assertFalse(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                alteredBody));
        assertFalse(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                alteredChecksum));
    }

    @Test
    public void malformedUnicodeAndAmbiguousAlphabetCharactersAreRejected() {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                GuardianOfflineRecoveryCode.issue(
                        GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        String code = issued.takeCodeForDisplay();

        assertFalse(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                code + "\u200b"));
        assertFalse(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                code.replaceFirst("[A-Z2-9]", "0")));
    }

    @Test
    public void nullAndWrongLengthCandidatesFailClosed() {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                GuardianOfflineRecoveryCode.issue(
                        GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        String code = issued.takeCodeForDisplay();

        assertFalse(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                null));
        assertFalse(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                code.substring(1)));
        assertFalse(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                code + "A"));
        assertFalse(GuardianOfflineRecoveryCode.matches(
                issued.getCredential(),
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                code));
    }

    @Test
    public void credentialIsIndependentOfClearTextAndCanBeRestoredFromStoredBytes() {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                GuardianOfflineRecoveryCode.issue(
                        GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        String code = issued.takeCodeForDisplay();
        GuardianOfflineRecoveryCode.Credential original = issued.getCredential();

        GuardianOfflineRecoveryCode.Credential restored =
                GuardianOfflineRecoveryCode.Credential.fromStored(
                        original.getAction(), original.getSalt(), original.getVerifier());

        assertTrue(GuardianOfflineRecoveryCode.matches(
                restored, GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN, code));
        assertFalse(original.toString().contains(code));
        assertFalse(issued.toString().contains(code));
    }

    @Test
    public void credentialDefensivelyCopiesSaltAndVerifier() {
        byte[] salt = new byte[16];
        byte[] verifier = new byte[32];
        new SecureRandom().nextBytes(salt);
        new SecureRandom().nextBytes(verifier);
        GuardianOfflineRecoveryCode.Credential credential =
                GuardianOfflineRecoveryCode.Credential.fromStored(
                        GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN, salt, verifier);

        byte[] expectedSalt = salt.clone();
        byte[] expectedVerifier = verifier.clone();
        salt[0] ^= 0x7f;
        verifier[0] ^= 0x7f;
        byte[] returnedSalt = credential.getSalt();
        byte[] returnedVerifier = credential.getVerifier();
        returnedSalt[1] ^= 0x7f;
        returnedVerifier[1] ^= 0x7f;

        assertArrayEquals(expectedSalt, credential.getSalt());
        assertArrayEquals(expectedVerifier, credential.getVerifier());
    }

    @Test
    public void issuedClearTextCanBeTakenOnlyOnce() {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                GuardianOfflineRecoveryCode.issue(
                        GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE);
        String code = issued.takeCodeForDisplay();

        assertNotNull(code);
        assertNull(issued.takeCodeForDisplay());
        assertTrue(issued.toString().contains("[REDACTED]"));
    }

    @Test
    public void invalidStoredCredentialIsRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                GuardianOfflineRecoveryCode.Credential.fromStored(
                        GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                        new byte[15], new byte[32]));
        assertThrows(IllegalArgumentException.class, () ->
                GuardianOfflineRecoveryCode.Credential.fromStored(
                        GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                        new byte[16], new byte[31]));
        assertThrows(IllegalArgumentException.class, () ->
                GuardianOfflineRecoveryCode.Credential.fromStored(
                        null, new byte[16], new byte[32]));
    }
}
