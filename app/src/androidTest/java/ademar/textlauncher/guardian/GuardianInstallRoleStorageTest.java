package ademar.textlauncher.guardian;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class GuardianInstallRoleStorageTest {
    private Context context;
    private GuardianPreferences preferences;

    @Before
    public void resetPreferences() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        preferences = new GuardianPreferences(context);
    }

    @Test
    public void genuinelyFreshInstallNeedsRoleChoice() {
        assertEquals(GuardianInstallRole.Role.UNSELECTED, preferences.getInstallRole(false));
    }

    @Test
    public void freshInstallCanSelectParentAndChoiceSurvivesNewPreferencesObject() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        assertEquals(GuardianInstallRole.Role.PARENT, preferences.getInstallRole(false));
        assertEquals(GuardianInstallRole.Role.PARENT,
                new GuardianPreferences(context).getInstallRole(false));
    }

    @Test
    public void freshInstallCanSelectChildAndChoiceSurvivesNewPreferencesObject() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.CHILD));
        assertEquals(GuardianInstallRole.Role.CHILD, preferences.getInstallRole(false));
        assertEquals(GuardianInstallRole.Role.CHILD,
                new GuardianPreferences(context).getInstallRole(false));
    }

    @Test
    public void legacyParentPinMigratesExistingInstallationToChild() {
        preferences.setParentPin("246810");
        assertEquals(GuardianInstallRole.Role.CHILD, preferences.getInstallRole(false));
        assertEquals(GuardianInstallRole.Role.CHILD, preferences.getInstallRole(false));
    }

    @Test
    public void legacyApprovedAppsMigrateExistingInstallationToChild() {
        preferences.setApprovedAppPackages(java.util.Collections.singleton("com.example.school"));
        assertEquals(GuardianInstallRole.Role.CHILD, preferences.getInstallRole(false));
    }

    @Test
    public void existingHomeSelectionMigratesEmptyInstallationToChild() {
        assertEquals(GuardianInstallRole.Role.CHILD, preferences.getInstallRole(true));
    }

    @Test
    public void legacyChildSettingsCannotBeConvertedToParentDuringMigration() {
        preferences.setParentPin("246810");
        assertFalse(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        assertEquals(GuardianInstallRole.Role.CHILD, preferences.getInstallRole(false));
    }

    @Test
    public void conflictingParentMarkerAndLegacyChildSettingsResolveToChild() {
        preferences.setParentPin("246810");
        boolean saved = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().putString("installation_role", "parent").commit();
        assertTrue(saved);

        assertEquals(GuardianInstallRole.Role.CHILD, preferences.getInstallRole(false));
        assertFalse(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        assertEquals(GuardianInstallRole.Role.CHILD,
                new GuardianPreferences(context).getInstallRole(false));
    }

    @Test
    public void selectedRoleCannotBeSilentlySwitched() {
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        assertFalse(preferences.selectInstallRole(GuardianInstallRole.Role.CHILD));
        assertEquals(GuardianInstallRole.Role.PARENT, preferences.getInstallRole(false));
    }

    @Test
    public void emptyOrUnknownRoleSelectionIsRejected() {
        assertFalse(preferences.selectInstallRole(null));
        assertFalse(preferences.selectInstallRole(GuardianInstallRole.Role.UNSELECTED));
        assertEquals(GuardianInstallRole.Role.UNSELECTED, preferences.getInstallRole(false));
    }

    @Test
    public void unknownRoleWithoutLegacyChildHistoryRemainsUnselected() {
        boolean saved = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().putString("installation_role", "damaged-value").commit();
        assertTrue(saved);

        assertEquals(GuardianInstallRole.Role.UNSELECTED,
                preferences.getInstallRole(false));
    }

    @Test
    public void nonPinChildConfigurationAlsoPreventsParentSelection() {
        preferences.setDailyTimeLimitEnabled(true);

        assertFalse(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        assertEquals(GuardianInstallRole.Role.CHILD, preferences.getInstallRole(false));
    }

    @Test
    public void wrongTypeRoleMarkerWithoutLegacyHistoryRemainsUnselectedAndCanBeReplaced() {
        boolean saved = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().putBoolean("installation_role", true).commit();
        assertTrue(saved);

        assertEquals(GuardianInstallRole.Role.UNSELECTED,
                preferences.getInstallRole(false));
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        assertEquals(GuardianInstallRole.Role.PARENT, preferences.getInstallRole(false));
    }

    @Test
    public void wrongTypeRoleMarkerWithLegacyChildSettingsMigratesToChild() {
        preferences.setDailyTimeLimitEnabled(true);
        boolean saved = context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().putBoolean("installation_role", true).commit();
        assertTrue(saved);

        assertEquals(GuardianInstallRole.Role.CHILD, preferences.getInstallRole(false));
        assertEquals("child", context.getSharedPreferences(
                "little_guardian_parent_settings", Context.MODE_PRIVATE)
                .getString("installation_role", null));
    }

    @Test
    public void corruptedRoleWithLegacyChildDataFailsSafeToChild() {
        preferences.setParentPin("246810");
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().putString("installation_role", "unknown").commit();
        assertEquals(GuardianInstallRole.Role.CHILD, preferences.getInstallRole(false));
    }
}
