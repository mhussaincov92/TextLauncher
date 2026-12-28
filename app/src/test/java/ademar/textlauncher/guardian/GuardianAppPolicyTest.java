package ademar.textlauncher.guardian;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GuardianAppPolicyTest {
    @Test
    public void blocksExternalBrowsers() {
        assertFalse(GuardianAppPolicy.isSelectableApp("com.android.chrome"));
        assertFalse(GuardianAppPolicy.isSelectableApp("org.mozilla.firefox"));
        assertFalse(GuardianAppPolicy.isSelectableApp("com.brave.browser"));
    }

    @Test
    public void blocksSystemEscapeApps() {
        assertFalse(GuardianAppPolicy.isSelectableApp("com.android.settings"));
        assertFalse(GuardianAppPolicy.isSelectableApp("com.android.vending"));
        assertFalse(GuardianAppPolicy.isSelectableApp("com.google.android.apps.nbu.files"));
        assertFalse(GuardianAppPolicy.isSelectableApp("com.android.launcher3"));
    }

    @Test
    public void blocksCommonSpeechEnginesFromAppAllowlist() {
        assertFalse(GuardianAppPolicy.isSelectableApp("com.reecedunn.espeak"));
        assertFalse(GuardianAppPolicy.isSelectableApp("eu.appsuite.espeakng"));
        assertFalse(GuardianAppPolicy.isSelectableApp("com.redzoc.ramees.tts.espeak"));
        assertFalse(GuardianAppPolicy.isSelectableApp("com.google.android.tts"));
        assertFalse(GuardianAppPolicy.isSelectableApp("com.samsung.android.tts"));
    }

    @Test
    public void allowsLearningAppsAndGames() {
        assertTrue(GuardianAppPolicy.isSelectableApp("net.gcompris.full"));
        assertTrue(GuardianAppPolicy.isSelectableApp("org.scratchjr.android"));
        assertTrue(GuardianAppPolicy.isSelectableApp("com.kiloo.subwaysurf"));
    }

    @Test
    public void rejectsEmptyPackageNames() {
        assertFalse(GuardianAppPolicy.isSelectableApp(""));
        assertFalse(GuardianAppPolicy.isSelectableApp("   "));
        assertFalse(GuardianAppPolicy.isSelectableApp(null));
    }
}
