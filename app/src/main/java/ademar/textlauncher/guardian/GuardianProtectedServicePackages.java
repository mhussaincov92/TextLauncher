package ademar.textlauncher.guardian;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.view.accessibility.AccessibilityManager;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds Android speech engines and accessibility-service providers so the
 * time limiter never treats these supporting services as suspendable games.
 *
 * Package discovery is cached briefly to avoid repeating PackageManager and
 * AccessibilityManager queries on every usage-monitor pass. Package-change
 * broadcasts can invalidate the cache immediately.
 */
public final class GuardianProtectedServicePackages {
    private static final String ACCESSIBILITY_SERVICE_ACTION =
            "android.accessibilityservice.AccessibilityService";
    private static final long CACHE_TTL_MILLIS = 60_000L;
    private static final Object CACHE_LOCK = new Object();

    private static volatile Set<String> cachedPackages;
    private static volatile long cachedAtElapsedRealtime;

    private GuardianProtectedServicePackages() {
    }

    public static Set<String> getProtectedPackages(Context context) {
        long now = SystemClock.elapsedRealtime();
        Set<String> result = cachedPackages;
        if (result != null && now - cachedAtElapsedRealtime < CACHE_TTL_MILLIS) {
            return result;
        }

        synchronized (CACHE_LOCK) {
            now = SystemClock.elapsedRealtime();
            result = cachedPackages;
            if (result != null && now - cachedAtElapsedRealtime < CACHE_TTL_MILLIS) {
                return result;
            }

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

            cachedPackages = Collections.unmodifiableSet(packages);
            cachedAtElapsedRealtime = now;
            return cachedPackages;
        }
    }

    /** Call after a package is installed, removed or replaced. */
    public static void invalidateCache() {
        synchronized (CACHE_LOCK) {
            cachedPackages = null;
            cachedAtElapsedRealtime = 0L;
        }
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
