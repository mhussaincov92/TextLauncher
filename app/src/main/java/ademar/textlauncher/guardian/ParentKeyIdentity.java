package ademar.textlauncher.guardian;

import android.content.Context;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyInfo;
import android.security.keystore.KeyProperties;

import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.UnrecoverableKeyException;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.InvalidKeySpecException;
import java.util.concurrent.Executor;

/**
 * Parent-role-only Android Keystore identity and authenticated signing bridge.
 *
 * This class deliberately does not create a key automatically, replace a key,
 * pair a child, persist replay state, or execute either recovery action.
 */
public final class ParentKeyIdentity {
    public static final String KEY_ALIAS = "little_guardian_parent_signing_p256_v1";
    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";

    public enum SecurityLevel {
        STRONGBOX,
        TRUSTED_ENVIRONMENT,
        SOFTWARE,
        UNKNOWN_SECURE,
        UNKNOWN
    }

    public interface ApprovalCallback {
        void onApprovalReady(String approvalQr);
        void onAuthenticationError(int errorCode, CharSequence message);
        void onAuthenticationFailed();
    }

    private ParentKeyIdentity() { }

    /** API 26-29 support strong biometrics only for auth-per-use CryptoObjects. */
    public static int allowedAuthenticators() {
        int allowed = BiometricManager.Authenticators.BIOMETRIC_STRONG;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            allowed |= BiometricManager.Authenticators.DEVICE_CREDENTIAL;
        }
        return allowed;
    }

    public static int authenticatorAvailability(Context context) {
        return BiometricManager.from(context.getApplicationContext())
                .canAuthenticate(allowedAuthenticators());
    }

    static KeyGenParameterSpec keyGenerationSpecForCurrentApi() {
        KeyGenParameterSpec.Builder builder = new KeyGenParameterSpec.Builder(
                KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(true)
                // A changed biometric enrolment invalidates this identity. It must be
                // explicitly re-paired; never mint a replacement behind the parent's back.
                .setInvalidatedByBiometricEnrollment(true);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0,
                    KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL);
        } else {
            // -1 means the user must authenticate for every cryptographic operation.
            // Android 9-10 cannot combine a device credential with a crypto-bound prompt.
            builder.setUserAuthenticationValidityDurationSeconds(-1);
        }
        return builder.build();
    }

    /**
     * Creates the parent's one signing identity. Must be called only after an explicit
     * parent action. Existing aliases are never overwritten, including invalidated keys.
     */
    public static KeyPair createSigningKey(Context context) throws GeneralSecurityException {
        Context app = context.getApplicationContext();
        requireParentRole(app);
        KeyStore store = loadKeyStore();
        if (store.containsAlias(KEY_ALIAS)) {
            throw new GeneralSecurityException(
                    "A Parent Key already exists. It must be recovered or explicitly revoked; it will not be replaced.");
        }

        int availability = authenticatorAvailability(app);
        if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
            throw new GeneralSecurityException(
                    "This device does not currently have a supported strong authenticator for Parent Key signing. "
                            + "No weaker authentication has been selected. Android status: " + availability);
        }

        KeyPairGenerator generator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_EC, KEYSTORE_PROVIDER);
        generator.initialize(keyGenerationSpecForCurrentApi());
        generator.generateKeyPair();

        // Read the generated key back from Android Keystore. Do not return a software copy.
        KeyPair pair = loadSigningKeyPair(app);
        KeyInfo info = keyInfoFor(pair.getPrivate());
        verifyAuthenticationPolicy(info);
        return pair;
    }

    /** Returns null when no key exists; an invalidated or unreadable key is an error. */
    public static KeyPair loadSigningKeyPair(Context context) throws GeneralSecurityException {
        Context app = context.getApplicationContext();
        requireParentRole(app);
        KeyStore store = loadKeyStore();
        if (!store.containsAlias(KEY_ALIAS)) return null;

        final Key key;
        try {
            key = store.getKey(KEY_ALIAS, null);
        } catch (UnrecoverableKeyException invalidated) {
            throw new GeneralSecurityException(
                    "The Parent Key is no longer usable. Do not replace it automatically.", invalidated);
        }
        if (!(key instanceof PrivateKey)) {
            throw new GeneralSecurityException(
                    "The Parent Key private key is missing or invalid. Do not generate a replacement.");
        }
        java.security.cert.Certificate certificate = store.getCertificate(KEY_ALIAS);
        if (certificate == null || certificate.getPublicKey() == null) {
            throw new GeneralSecurityException("The Parent Key certificate is missing.");
        }
        return new KeyPair(certificate.getPublicKey(), (PrivateKey) key);
    }

    public static boolean hasSigningKey(Context context) throws GeneralSecurityException {
        requireParentRole(context.getApplicationContext());
        return loadKeyStore().containsAlias(KEY_ALIAS);
    }

    /** Returns Keystore metadata for truthful hardware/authentication reporting. */
    public static KeyInfo keyInfo(Context context) throws GeneralSecurityException {
        KeyPair pair = loadSigningKeyPair(context);
        if (pair == null) throw new GeneralSecurityException("No Parent Key exists on this installation.");
        KeyInfo info = keyInfoFor(pair.getPrivate());
        verifyAuthenticationPolicy(info);
        return info;
    }

    public static SecurityLevel securityLevel(Context context) throws GeneralSecurityException {
        KeyInfo info = keyInfo(context);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            switch (info.getSecurityLevel()) {
                case KeyProperties.SECURITY_LEVEL_STRONGBOX:
                    return SecurityLevel.STRONGBOX;
                case KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT:
                    return SecurityLevel.TRUSTED_ENVIRONMENT;
                case KeyProperties.SECURITY_LEVEL_SOFTWARE:
                    return SecurityLevel.SOFTWARE;
                case KeyProperties.SECURITY_LEVEL_UNKNOWN_SECURE:
                    return SecurityLevel.UNKNOWN_SECURE;
                default:
                    return SecurityLevel.UNKNOWN;
            }
        }
        return info.isInsideSecureHardware()
                ? SecurityLevel.TRUSTED_ENVIRONMENT : SecurityLevel.SOFTWARE;
    }

    /**
     * Shows a per-use biometric/device-credential prompt over a prepared signature.
     * Callers must display the exact child identity and requested action before invoking it.
     * The returned QR is not wired to any recovery action.
     */
    public static void authenticateAndCreateApproval(
            FragmentActivity activity,
            ParentKeyProtocol.Challenge challenge,
            ApprovalCallback callback) throws GeneralSecurityException {
        if (activity == null || challenge == null || callback == null) {
            throw new IllegalArgumentException("Activity, challenge and callback are required.");
        }
        requireParentRole(activity);
        KeyPair pair = loadSigningKeyPair(activity);
        if (pair == null) {
            throw new GeneralSecurityException("Create the Parent Key on this installation first.");
        }

        Signature operation = ParentKeyProtocol.createApprovalSignatureOperation(
                challenge, pair.getPrivate());
        int authenticators = allowedAuthenticators();
        int availability = BiometricManager.from(activity).canAuthenticate(authenticators);
        if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
            callback.onAuthenticationError(availability,
                    "No supported strong authenticator is available. The approval was not signed.");
            return;
        }

        Executor mainExecutor = ContextCompat.getMainExecutor(activity);
        BiometricPrompt prompt = new BiometricPrompt(activity, mainExecutor,
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        try {
                            // Re-check the role after the prompt. A role change during
                            // authentication must not produce a Parent approval.
                            requireParentRole(activity);
                            BiometricPrompt.CryptoObject crypto = result.getCryptoObject();
                            Signature authenticated = crypto == null ? null : crypto.getSignature();
                            if (authenticated == null) {
                                callback.onAuthenticationError(
                                        BiometricPrompt.ERROR_UNABLE_TO_PROCESS,
                                        "Android did not return the authenticated signing operation.");
                                return;
                            }
                            callback.onApprovalReady(
                                    ParentKeyProtocol.completeApprovalQr(challenge, authenticated));
                        } catch (GeneralSecurityException failure) {
                            callback.onAuthenticationError(
                                    BiometricPrompt.ERROR_UNABLE_TO_PROCESS,
                                    failure.getMessage());
                        }
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        callback.onAuthenticationError(errorCode, errString);
                    }

                    @Override
                    public void onAuthenticationFailed() {
                        callback.onAuthenticationFailed();
                    }
                });

        BiometricPrompt.PromptInfo.Builder promptBuilder = new BiometricPrompt.PromptInfo.Builder()
                .setTitle("Approve Parent Key request")
                .setSubtitle(actionLabel(challenge.getAction()))
                .setDescription("Authenticate to sign this one-use request. The child device checks its 200-second expiry.")
                .setConfirmationRequired(true)
                .setAllowedAuthenticators(authenticators);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            promptBuilder.setNegativeButtonText("Cancel");
        }
        prompt.authenticate(promptBuilder.build(), new BiometricPrompt.CryptoObject(operation));
    }

    private static String actionLabel(ParentKeyProtocol.Action action) {
        if (action == ParentKeyProtocol.Action.RESET_PARENT_PIN) {
            return "Reset the parent PIN on the child device";
        }
        return "Restore normal phone use on the child device";
    }

    private static void verifyAuthenticationPolicy(KeyInfo info) throws GeneralSecurityException {
        if (!info.isUserAuthenticationRequired()
                || info.getUserAuthenticationValidityDurationSeconds() > 0) {
            throw new GeneralSecurityException(
                    "Parent Key does not require fresh authentication for every signature.");
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            int expected = KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL;
            if (info.getUserAuthenticationType() != expected) {
                throw new GeneralSecurityException(
                        "Parent Key authentication policy does not match the supported strong authenticators.");
            }
        }
    }

    private static KeyInfo keyInfoFor(PrivateKey privateKey) throws GeneralSecurityException {
        try {
            KeyFactory factory = KeyFactory.getInstance(privateKey.getAlgorithm(), KEYSTORE_PROVIDER);
            return factory.getKeySpec(privateKey, KeyInfo.class);
        } catch (InvalidKeySpecException failure) {
            throw new GeneralSecurityException("Android Keystore key metadata could not be read.", failure);
        }
    }

    private static KeyStore loadKeyStore() throws GeneralSecurityException {
        try {
            KeyStore store = KeyStore.getInstance(KEYSTORE_PROVIDER);
            store.load(null);
            return store;
        } catch (java.io.IOException | java.security.KeyStoreException
                 | java.security.NoSuchAlgorithmException | java.security.cert.CertificateException failure) {
            throw new GeneralSecurityException("Android Keystore is unavailable.", failure);
        }
    }

    private static void requireParentRole(Context context) throws GeneralSecurityException {
        GuardianPreferences preferences = new GuardianPreferences(context);
        if (preferences.getInstallRole(false) != GuardianInstallRole.Role.PARENT) {
            throw new GeneralSecurityException("Parent Key identity is available only in Parent phone mode.");
        }
    }
}
