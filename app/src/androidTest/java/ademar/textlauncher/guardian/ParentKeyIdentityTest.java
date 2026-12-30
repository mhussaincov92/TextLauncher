package ademar.textlauncher.guardian;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import androidx.biometric.BiometricManager;

import ademar.textlauncher.Activity;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.security.GeneralSecurityException;
import java.security.KeyStore;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class ParentKeyIdentityTest {
    private Context context;
    private GuardianPreferences preferences;
    private ComponentName childHomeComponent;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = new GuardianPreferences(context);
        childHomeComponent = new ComponentName(context, Activity.class);
        context.getPackageManager().setComponentEnabledSetting(
                childHomeComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                PackageManager.DONT_KILL_APP);
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
    }

    @After
    public void restoreChildHomeComponent() {
        if (context != null && childHomeComponent != null) {
            context.getPackageManager().setComponentEnabledSetting(
                    childHomeComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                    PackageManager.DONT_KILL_APP);
        }
    }

    @Test
    public void childRoleCannotCreateOrLoadParentSigningIdentity() throws Exception {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.CHILD));
        assertThrows(GeneralSecurityException.class,
                () -> ParentKeyIdentity.createSigningKey(context));
        assertThrows(GeneralSecurityException.class,
                () -> ParentKeyIdentity.loadSigningKeyPair(context));
    }

    @Test
    public void keySpecificationRequiresFreshStrongAuthenticationAndP256() {
        KeyGenParameterSpec spec = ParentKeyIdentity.keyGenerationSpecForCurrentApi();
        assertTrue(spec.isUserAuthenticationRequired());
        assertTrue(spec.isInvalidatedByBiometricEnrollment());
        assertEquals(KeyProperties.PURPOSE_SIGN, spec.getPurposes());
        assertTrue(java.util.Arrays.asList(spec.getDigests())
                .contains(KeyProperties.DIGEST_SHA256));
        assertEquals("secp256r1",
                ((java.security.spec.ECGenParameterSpec) spec.getAlgorithmParameterSpec()).getName());

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            assertEquals(0, spec.getUserAuthenticationValidityDurationSeconds());
            assertEquals(KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL,
                    spec.getUserAuthenticationType());
            assertEquals(BiometricManager.Authenticators.BIOMETRIC_STRONG
                            | BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                    ParentKeyIdentity.allowedAuthenticators());
        } else {
            assertEquals(-1, spec.getUserAuthenticationValidityDurationSeconds());
            assertEquals(BiometricManager.Authenticators.BIOMETRIC_STRONG,
                    ParentKeyIdentity.allowedAuthenticators());
        }
    }

    @Test
    public void parentModeDoesNotGenerateAnIdentityWithoutAnExplicitAction() throws Exception {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        boolean existedBefore = store.containsAlias(ParentKeyIdentity.KEY_ALIAS);
        try (ActivityScenario<ParentKeyActivity> scenario =
                     ActivityScenario.launch(ParentKeyActivity.class)) {
            // The current Parent Key screen is intentionally informational only.
        }
        store.load(null);
        assertEquals("Opening Parent Key must not create or replace an identity",
                existedBefore, store.containsAlias(ParentKeyIdentity.KEY_ALIAS));
    }

    @Test
    public void unsupportedStrongAuthenticatorDoesNotCreateAKey() throws Exception {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        boolean existedBefore = store.containsAlias(ParentKeyIdentity.KEY_ALIAS);
        int availability = ParentKeyIdentity.authenticatorAvailability(context);
        if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
            assertThrows(GeneralSecurityException.class,
                    () -> ParentKeyIdentity.createSigningKey(context));
            store.load(null);
            assertEquals("A failed key-creation attempt must not change the existing alias",
                    existedBefore, store.containsAlias(ParentKeyIdentity.KEY_ALIAS));
        }
    }
}
