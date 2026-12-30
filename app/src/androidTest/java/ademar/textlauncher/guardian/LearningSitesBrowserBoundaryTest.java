package ademar.textlauncher.guardian;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.net.Uri;
import android.os.Message;
import android.util.Log;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.SafeBrowsingResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.ServiceWorkerController;
import android.webkit.ServiceWorkerWebSettings;
import android.webkit.WebResourceResponse;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.LocalTime;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Before;
import org.junit.Test;
import org.junit.Assume;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class LearningSitesBrowserBoundaryTest {
    private Context context;
    private GuardianPreferences preferences;

    @Before
    public void resetBrowserPolicy() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.getSharedPreferences("little_guardian_parent_settings", Context.MODE_PRIVATE)
                .edit().clear().commit();
        preferences = new GuardianPreferences(context);
        preferences.setAllowedDomains(Collections.singleton("school.example.org"));
        preferences.setWebsiteSubdomainsAllowed(true);
        preferences.setWebsiteAccessWindowEnabled(false);
    }

    private WebResourceRequest request(String url, boolean mainFrame, boolean redirect) {
        return request(url, mainFrame, redirect, "GET");
    }

    private WebResourceRequest request(
            String url, boolean mainFrame, boolean redirect, String method) {
        return (WebResourceRequest) Proxy.newProxyInstance(
                WebResourceRequest.class.getClassLoader(),
                new Class<?>[]{WebResourceRequest.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method methodCall, Object[] args) {
                        switch (methodCall.getName()) {
                            case "getUrl":
                                return Uri.parse(url);
                            case "isForMainFrame":
                                return mainFrame;
                            case "isRedirect":
                                return redirect;
                            case "hasGesture":
                                return true;
                            case "getMethod":
                                return method;
                            case "getRequestHeaders":
                                return Collections.<String, String>emptyMap();
                            case "toString":
                                return "TestWebResourceRequest(" + url + ")";
                            case "hashCode":
                                return System.identityHashCode(proxy);
                            case "equals":
                                return proxy == args[0];
                            default:
                                return null;
                        }
                    }
                });
    }

    private void closeAccessWindowNow() {
        LocalTime current = LocalTime.now();
        int now = current.getHour() * 60 + current.getMinute();
        int start = (now + 720) % (24 * 60);
        int end = (start + 1) % (24 * 60);
        preferences.setWebsiteAccessWindow(start, end);
    }

    @Test
    public void modernLegacyFrameAndRedirectPathsShareTheSameHostPolicy() {
        try (ActivityScenario<LearningSitesActivity> scenario =
                     ActivityScenario.launch(LearningSitesActivity.class)) {
            scenario.onActivity(activity -> {
                WebView view = new WebView(activity);
                WebViewClient client = activity.createWebViewClient();

                assertFalse(client.shouldOverrideUrlLoading(view,
                        "https://school.example.org/lesson"));
                assertFalse(client.shouldOverrideUrlLoading(view,
                        request("https://class.school.example.org/frame", false, false)));

                assertTrue(client.shouldOverrideUrlLoading(view,
                        request("https://attacker.test/redirect", true, true)));
                assertTrue(client.shouldOverrideUrlLoading(view,
                        request("https://school.example.org.attacker.test/frame", false, false)));
                assertTrue(client.shouldOverrideUrlLoading(view,
                        "https://attacker.test/legacy"));
                view.destroy();
            });
        }
    }

    @Test
    public void exactHostPreferenceIsEnforcedByBothWebViewCallbackOverloads() {
        preferences.setWebsiteSubdomainsAllowed(false);
        try (ActivityScenario<LearningSitesActivity> scenario =
                     ActivityScenario.launch(LearningSitesActivity.class)) {
            scenario.onActivity(activity -> {
                WebView view = new WebView(activity);
                WebViewClient client = activity.createWebViewClient();

                assertFalse(client.shouldOverrideUrlLoading(view,
                        "https://school.example.org/exact"));
                assertTrue(client.shouldOverrideUrlLoading(view,
                        "https://www.school.example.org/subdomain"));
                assertTrue(client.shouldOverrideUrlLoading(view,
                        request("https://www.school.example.org/frame", false, false)));
                view.destroy();
            });
        }
    }

    @Test
    public void resourceRequestsOnlyLoadFromApprovedHttpsHosts() {
        try (ActivityScenario<LearningSitesActivity> scenario =
                     ActivityScenario.launch(LearningSitesActivity.class)) {
            scenario.onActivity(activity -> {
                WebView view = new WebView(activity);
                WebViewClient client = activity.createWebViewClient();

                assertNull(client.shouldInterceptRequest(view,
                        request("https://school.example.org/assets/lesson.js", false, false)));
                assertNull(client.shouldInterceptRequest(view,
                        request("data:image/png;base64,AAAA", false, false)));
                WebResourceResponse topLevelData = client.shouldInterceptRequest(view,
                        request("data:text/html,<h1>not a site</h1>", true, false));
                assertNotNull(topLevelData);
                assertEquals(403, topLevelData.getStatusCode());

                WebResourceResponse tracker = client.shouldInterceptRequest(view,
                        request("https://tracker.test/pixel", false, false));
                assertNotNull(tracker);
                assertEquals(403, tracker.getStatusCode());

                WebResourceResponse postToUnapprovedHost = client.shouldInterceptRequest(view,
                        request("https://tracker.test/collect", true, false, "POST"));
                assertNotNull(postToUnapprovedHost);
                assertEquals(403, postToUnapprovedHost.getStatusCode());

                WebResourceResponse insecure = client.shouldInterceptRequest(view,
                        request("http://school.example.org/insecure.js", false, false));
                assertNotNull(insecure);
                assertEquals(403, insecure.getStatusCode());
                view.destroy();
            });
        }
    }

    @Test
    public void bothCallbacksEnforceClosedAccessHoursAndAllowInternalBlankPage() {
        closeAccessWindowNow();
        try (ActivityScenario<LearningSitesActivity> scenario =
                     ActivityScenario.launch(LearningSitesActivity.class)) {
            scenario.onActivity(activity -> {
                WebView view = new WebView(activity);
                WebViewClient client = activity.createWebViewClient();

                assertTrue(client.shouldOverrideUrlLoading(view,
                        "https://school.example.org/legacy"));
                assertTrue(client.shouldOverrideUrlLoading(view,
                        request("https://school.example.org/modern", true, false)));
                assertTrue(client.shouldOverrideUrlLoading(view,
                        request("https://class.school.example.org/frame", false, false)));
                WebResourceResponse blockedResource = client.shouldInterceptRequest(view,
                        request("https://school.example.org/assets/lesson.js", false, false));
                assertNotNull(blockedResource);
                assertEquals(403, blockedResource.getStatusCode());

                assertFalse(client.shouldOverrideUrlLoading(view, "about:blank"));
                assertFalse(client.shouldOverrideUrlLoading(view,
                        request("about:blank", true, false)));
                view.destroy();
            });
        }
    }


    private String describePackage(String packageName) {
        PackageManager packageManager = context.getPackageManager();
        try {
            PackageInfo info = packageManager.getPackageInfo(packageName, 0);
            boolean enabled = packageManager.getApplicationInfo(packageName, 0).enabled;
            return "installed=true; enabled=" + enabled
                    + "; versionName=" + info.versionName
                    + "; versionCode=" + info.versionCode;
        } catch (PackageManager.NameNotFoundException exception) {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? "not-found-or-hidden-by-package-visibility"
                    : "not-installed";
        }
    }

    private String describeSafeBrowsingManifestMetadata() {
        try {
            ApplicationInfo appInfo = context.getPackageManager().getApplicationInfo(
                    context.getPackageName(), PackageManager.GET_META_DATA);
            Bundle metadata = appInfo.metaData;
            String key = "android.webkit.WebView.EnableSafeBrowsing";
            if (metadata == null || !metadata.containsKey(key)) {
                return "<absent; platform/provider default applies>";
            }
            return String.valueOf(metadata.get(key));
        } catch (PackageManager.NameNotFoundException exception) {
            return "<could not read own application metadata>";
        }
    }

    private boolean startSafeBrowsingAndAwait() throws InterruptedException {
        CountDownLatch initialized = new CountDownLatch(1);
        AtomicBoolean available = new AtomicBoolean(false);
        WebView.startSafeBrowsing(context.getApplicationContext(), success -> {
            available.set(Boolean.TRUE.equals(success));
            initialized.countDown();
        });
        assertTrue("WebView Safe Browsing warm-up must return a result",
                initialized.await(10, TimeUnit.SECONDS));
        return available.get();
    }

    @Test
    public void safeBrowsingWarmupAndEffectiveWebViewSettingAreReportedSeparately()
            throws Exception {
        String tag = "LittleGuardianWebViewTest";
        PackageInfo provider = WebView.getCurrentWebViewPackage();
        String providerDescription = provider == null
                ? "unknown WebView provider"
                : provider.packageName + " " + provider.versionName
                        + " (versionCode " + provider.versionCode + ")";
        String verifierConsentHint = Settings.Secure.getString(
                context.getContentResolver(), "package_verifier_user_consent");
        String apkUploadHint = Settings.Global.getString(
                context.getContentResolver(), "upload_apk_enable");
        String verifierEnabledHint = Settings.Global.getString(
                context.getContentResolver(), "package_verifier_enable");

        Log.i(tag, "DEVICE_SDK=" + Build.VERSION.SDK_INT
                + "; RELEASE=" + Build.VERSION.RELEASE
                + "; FINGERPRINT=" + Build.FINGERPRINT);
        Log.i(tag, "PROVIDER=" + providerDescription
                + "; APP_SAFE_BROWSING_MANIFEST="
                + describeSafeBrowsingManifestMetadata());
        Log.i(tag, "GMS_PACKAGE=" + describePackage("com.google.android.gms")
                + "; PLAY_STORE_PACKAGE=" + describePackage("com.android.vending"));
        Log.i(tag, "PACKAGE_VERIFIER_USER_CONSENT_SECURE_HINT=" + verifierConsentHint
                + "; UPLOAD_APK_ENABLE_GLOBAL_HINT=" + apkUploadHint
                + "; PACKAGE_VERIFIER_ENABLED_GLOBAL_HINT=" + verifierEnabledHint
                + "; NOTE=diagnostic hints only; Chromium M69 asks PlatformServiceBridge "
                + "for the actual Verify Apps consent result");

        boolean warmupSucceeded = startSafeBrowsingAndAwait();

        try (ActivityScenario<LearningSitesActivity> scenario =
                     ActivityScenario.launch(LearningSitesActivity.class)) {
            scenario.onActivity(activity -> {
                WebView settingProbe = new WebView(activity);
                boolean initialSetting = settingProbe.getSettings().getSafeBrowsingEnabled();
                settingProbe.getSettings().setSafeBrowsingEnabled(false);
                boolean afterExplicitDisable =
                        settingProbe.getSettings().getSafeBrowsingEnabled();
                settingProbe.getSettings().setSafeBrowsingEnabled(true);
                boolean afterExplicitEnable =
                        settingProbe.getSettings().getSafeBrowsingEnabled();

                WebView learningSitesView = activity.createWebView();
                boolean learningSitesEnabled =
                        learningSitesView.getSettings().getSafeBrowsingEnabled();
                Log.i(tag, "SAFE_BROWSING_WARMUP_SUCCEEDED=" + warmupSucceeded
                        + "; RAW_WEBVIEW_INITIAL=" + initialSetting
                        + "; RAW_WEBVIEW_AFTER_SET_FALSE=" + afterExplicitDisable
                        + "; RAW_WEBVIEW_AFTER_SET_TRUE=" + afterExplicitEnable
                        + "; LEARNING_SITES_EFFECTIVE_SETTING=" + learningSitesEnabled);

                assertFalse("An explicit per-WebView Safe Browsing disable must read back false",
                        afterExplicitDisable);

                if (warmupSucceeded && !learningSitesEnabled) {
                    Log.w(tag, "SAFE_BROWSING_NOT_EFFECTIVE: provider warm-up succeeded, "
                            + "but the WebView getter is gated off by the provider's resolved "
                            + "user-consent or provider policy. Do not claim threat checking is active.");
                } else if (!warmupSucceeded) {
                    Log.w(tag, "SAFE_BROWSING_WARMUP_UNAVAILABLE: provider did not confirm "
                            + "Safe Browsing warm-up. Do not claim threat checking is active.");
                } else {
                    Log.i(tag, "SAFE_BROWSING_EFFECTIVE_SETTING_ENABLED: behavioral probe "
                            + "will verify that a known test threat is blocked.");
                }

                settingProbe.destroy();
                learningSitesView.destroy();
            });
        }
    }

    @Test
    public void safeBrowsingBlocksChromiumDocumentedMalwareTestUrlWhenEffective()
            throws Exception {
        String testUrl = "chrome://safe-browsing/match?type=malware";
        boolean warmupSucceeded = startSafeBrowsingAndAwait();
        Assume.assumeTrue(
                "Skipped: this WebView provider did not confirm Safe Browsing warm-up",
                warmupSucceeded);

        CountDownLatch safeBrowsingHit = new CountDownLatch(1);
        AtomicInteger threatType = new AtomicInteger(-1);
        AtomicReference<String> blockedUrl = new AtomicReference<>();
        AtomicBoolean effectiveSetting = new AtomicBoolean(false);
        AtomicReference<WebView> probeView = new AtomicReference<>();

        try (ActivityScenario<LearningSitesActivity> scenario =
                     ActivityScenario.launch(LearningSitesActivity.class)) {
            scenario.onActivity(activity -> {
                // Reuse the actual Learning Sites WebView settings, but replace its client
                // only for this provider-level internal test URL. The production HTTPS
                // allowlist remains unchanged and is still independently tested above.
                WebView view = activity.createWebView();
                probeView.set(view);
                effectiveSetting.set(view.getSettings().getSafeBrowsingEnabled());
                if (!effectiveSetting.get()) {
                    view.destroy();
                    probeView.set(null);
                    return;
                }

                view.setWebViewClient(new WebViewClient() {
                    @Override
                    public void onSafeBrowsingHit(
                            WebView webView,
                            WebResourceRequest request,
                            int detectedThreatType,
                            SafeBrowsingResponse response) {
                        blockedUrl.set(request.getUrl().toString());
                        threatType.set(detectedThreatType);
                        response.backToSafety(false);
                        safeBrowsingHit.countDown();
                    }
                });
                view.loadUrl(testUrl);
            });

            Assume.assumeTrue(
                    "Skipped: provider reports Safe Browsing disabled for the Learning Sites WebView",
                    effectiveSetting.get());

            boolean wasBlocked = safeBrowsingHit.await(20, TimeUnit.SECONDS);
            scenario.onActivity(activity -> {
                WebView view = probeView.get();
                if (view != null) {
                    view.stopLoading();
                    view.destroy();
                    probeView.set(null);
                }
            });

            assertTrue("Effective Safe Browsing did not report the Chromium malware test URL",
                    wasBlocked);
            assertEquals("The provider reported a different URL for the malware test hit",
                    testUrl, blockedUrl.get());
            assertEquals("The provider did not classify the test hit as malware",
                    WebViewClient.SAFE_BROWSING_THREAT_MALWARE, threatType.get());
        }
    }

    @Test
    public void webViewSettingsDisableLocalFilesMixedContentPopupsAndThirdPartyCookies() {
        try (ActivityScenario<LearningSitesActivity> scenario =
                     ActivityScenario.launch(LearningSitesActivity.class)) {
            scenario.onActivity(activity -> {
                WebView view = activity.createWebView();
                WebSettings settings = view.getSettings();

                assertTrue(settings.getJavaScriptEnabled());
                assertTrue(settings.getDomStorageEnabled());
                assertFalse(settings.getAllowFileAccess());
                assertFalse(settings.getAllowContentAccess());
                assertFalse(settings.getJavaScriptCanOpenWindowsAutomatically());
                assertFalse(settings.supportMultipleWindows());
                // Safe Browsing support belongs to the active WebView provider.
                // Its startup result and enabled setting are checked separately below.
                assertTrue(settings.getMixedContentMode() == WebSettings.MIXED_CONTENT_NEVER_ALLOW);
                assertFalse(android.webkit.CookieManager.getInstance()
                        .acceptThirdPartyCookies(view));

                ServiceWorkerWebSettings workerSettings =
                        ServiceWorkerController.getInstance().getServiceWorkerWebSettings();
                assertFalse(workerSettings.getAllowFileAccess());
                assertFalse(workerSettings.getAllowContentAccess());
                view.destroy();
            });
        }
    }

    @Test
    public void serviceWorkerResourcesUseTheSameApprovedHostAndTimeWindowPolicy() {
        WebResourceResponse allowed = GuardianWebResourcePolicy.intercept(
                "https://school.example.org/offline/lesson.json", false, preferences);
        assertNull(allowed);

        WebResourceResponse blocked = GuardianWebResourcePolicy.intercept(
                "https://tracker.test/offline/pixel", false, preferences);
        assertNotNull(blocked);
        assertEquals(403, blocked.getStatusCode());

        closeAccessWindowNow();
        WebResourceResponse blockedByHours = GuardianWebResourcePolicy.intercept(
                "https://school.example.org/offline/lesson.json", false, preferences);
        assertNotNull(blockedByHours);
        assertEquals(403, blockedByHours.getStatusCode());
    }

    @Test
    public void webChromeClientDeniesPermissionsGeolocationAndPopups() {
        try (ActivityScenario<LearningSitesActivity> scenario =
                     ActivityScenario.launch(LearningSitesActivity.class)) {
            scenario.onActivity(activity -> {
                WebChromeClient client = activity.createWebChromeClient();
                AtomicBoolean denied = new AtomicBoolean(false);
                AtomicBoolean granted = new AtomicBoolean(false);
                PermissionRequest permission = new PermissionRequest() {
                    @Override public Uri getOrigin() { return Uri.parse("https://school.example.org"); }
                    @Override public String[] getResources() { return new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE}; }
                    @Override public void grant(String[] resources) { granted.set(true); }
                    @Override public void deny() { denied.set(true); }
                };

                client.onPermissionRequest(permission);
                assertTrue(denied.get());
                assertFalse(granted.get());

                AtomicBoolean locationAllowed = new AtomicBoolean(true);
                AtomicBoolean locationRemembered = new AtomicBoolean(true);
                client.onGeolocationPermissionsShowPrompt("https://school.example.org",
                        (origin, allow, remember) -> {
                            locationAllowed.set(allow);
                            locationRemembered.set(remember);
                        });
                assertFalse(locationAllowed.get());
                assertFalse(locationRemembered.get());
                assertFalse(client.onCreateWindow(null, false, true, (Message) null));
            });
        }
    }

}