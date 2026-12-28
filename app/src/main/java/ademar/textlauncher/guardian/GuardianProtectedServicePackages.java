package ademar.textlauncher.guardian;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.speech.tts.TextToSpeech;
import android.view.accessibility.AccessibilityManager;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds Android speech engines and accessibility-service providers so the
 * time limiter never treats these supporting services as suspendable games.
 */
public final class GuardianProtectedServicePackages {
    private static final String ACCESSIBILITY_SERVICE_ACTION =
            "android.accessibilityservice.AccessibilityService";

    private GuardianProtectedServicePackages() {
    }

    public static Set<String> getProtectedPackages(Context context) {
        Context appContext = context.getApplicationContext();
        PackageManager packageManager = appContext.getPackageManager();
        Set<String> packages = new HashSet<>();

        addServicePackages(
                packageManager,
                new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE),
                packages
        );
        addServicePackages(
                packageManager,
                new Intent(ACCESSIBILITY_SERVICE_ACTION),
                packages
        );

        AccessibilityManager accessibilityManager =
                (AccessibilityManager) appContext.getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (accessibilityManager != null) {
            List<AccessibilityServiceInfo> installed =
                    accessibilityManager.getInstalledAccessibilityServiceList();
            if (installed != null) {
                for (AccessibilityServiceInfo service : installed) {
                    if (service.getResolveInfo() != null
                            && service.getResolveInfo().serviceInfo != null) {
                        packages.add(service.getResolveInfo().serviceInfo.packageName);
                    }
                }
            }
        }
        return Collections.unmodifiableSet(packages);
    }

    private static void addServicePackages(
            PackageManager packageManager,
            Intent query,
            Set<String> packages
    ) {
        List<ResolveInfo> services = packageManager.queryIntentServices(query, 0);
        if (services == null) {
            return;
        }
        for (ResolveInfo resolved : services) {
            if (resolved.serviceInfo != null && resolved.serviceInfo.packageName != null) {
                packages.add(resolved.serviceInfo.packageName);
            }
        }
    }
}
