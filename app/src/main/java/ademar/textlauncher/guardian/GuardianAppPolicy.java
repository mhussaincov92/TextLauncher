package ademar.textlauncher.guardian;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Packages that must not be parent-approved for child mode.
 *
 * The child has a built-in, host-allowlisted learning browser. External
 * browsers, stores, Settings, installers and file managers would bypass the
 * intended narrow application/site experience.
 */
public final class GuardianAppPolicy {
    private static final Set<String> BLOCKED_PACKAGES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "ademar.textlauncher",
                    "com.localguardian.littleguardian",
                    "com.android.settings",
                    "com.android.launcher",
                    "com.android.launcher3",
                    "com.android.vending",
                    "com.android.packageinstaller",
                    "com.google.android.packageinstaller",
                    "com.google.android.permissioncontroller",
                    "com.android.permissioncontroller",
                    "com.android.documentsui",
                    "com.google.android.documentsui",
                    "com.google.android.apps.nbu.files",
                    "com.android.filemanager",
                    "com.mediatek.filemanager",
                    "com.android.chrome",
                    "com.chrome.beta",
                    "com.chrome.dev",
                    "org.mozilla.firefox",
                    "org.mozilla.fenix",
                    "com.brave.browser",
                    "com.microsoft.emmx",
                    "com.opera.browser",
                    "com.sec.android.app.sbrowser",
                    "com.duckduckgo.mobile.android",
                    "com.kiwibrowser.browser",
                    "com.vivaldi.browser",
                    "com.yandex.browser",
                    "com.UCMobile.intl",
                    "mobi.mgeek.TunnyBrowser",
                    "com.android.browser",
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.apps.searchlite",
                    "com.google.android.apps.assistant",
                    "com.google.android.apps.restore",
                    // Common Android TTS engines. Dynamic service discovery
                    // below covers vendor and future engines as well.
                    "com.reecedunn.espeak",
                    "eu.appsuite.espeakng",
                    "com.redzoc.ramees.tts.espeak",
                    "com.google.android.tts",
                    "com.samsung.android.tts",
                    "com.svox.pico"
            ))
    );

    private GuardianAppPolicy() {
    }

    public static boolean isSelectableApp(String packageName) {
        return packageName != null
                && !packageName.trim().isEmpty()
                && !BLOCKED_PACKAGES.contains(packageName);
    }
}
