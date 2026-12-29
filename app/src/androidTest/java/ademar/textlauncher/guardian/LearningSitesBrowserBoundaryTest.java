package ademar.textlauncher.guardian;

import android.content.Context;
import android.net.Uri;
import android.os.Message;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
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
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.Before;
import org.junit.Test;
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
                assertTrue(settings.getSafeBrowsingEnabled());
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