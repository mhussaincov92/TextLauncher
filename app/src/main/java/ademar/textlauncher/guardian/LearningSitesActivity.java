package ademar.textlauncher.guardian;

import ademar.textlauncher.R;

import android.app.Activity;
import android.graphics.Color;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.SslErrorHandler;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.ServiceWorkerWebSettings;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Offline-configured list of parent-approved HTTPS learning sites. */
public final class LearningSitesActivity extends Activity {
    private GuardianPreferences preferences;
    private GuardianUsageStatsReader usageStatsReader;
    private LinearLayout root;
    private WebView webView;
    private boolean showingPage;
    private boolean usageAccountingActive;
    private long usageSampleStart;
    private static final long USAGE_CHECK_INTERVAL_MILLIS = 5_000L;
    private final Handler usageHandler = new Handler(Looper.getMainLooper());
    private final Runnable usageTicker = new Runnable() {
        @Override
        public void run() {
            recordWebsiteUsageSlice();
            if (usageAccountingActive) {
                usageHandler.postDelayed(this, USAGE_CHECK_INTERVAL_MILLIS);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        GuardianPreferences installationPreferences = new GuardianPreferences(this);
        GuardianInstallRole.Role role = installationPreferences.getInstallRole(
                GuardianInstallRoleNavigation.isCurrentlySelectedAsHome(this));
        if (role != GuardianInstallRole.Role.CHILD) {
            GuardianInstallRoleNavigation.launchForRole(this, role);
            return;
        }
        preferences = installationPreferences;
        usageStatsReader = new GuardianUsageStatsReader(this);
        configureServiceWorkerProtection();
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        setContentView(root);
        showDomainPicker();
    }

    private void showDomainPicker() {
        stopWebsiteUsageAccounting();
        showingPage = false;
        root.removeAllViews();

        TextView heading = new TextView(this);
        heading.setText(R.string.learning_sites);
        heading.setTextSize(22f);
        heading.setTextColor(Color.BLACK);
        heading.setPadding(18, 18, 18, 12);
        root.addView(heading);

        List<String> domains = new ArrayList<>(preferences.getAllowedDomains());
        Collections.sort(domains);
        if (domains.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.no_sites);
            empty.setTextColor(Color.BLACK);
            empty.setPadding(18, 18, 18, 18);
            root.addView(empty);
            return;
        }

        for (String domain : domains) {
            Button button = new Button(this);
            button.setText(getString(R.string.open_learning_site, domain));
            button.setAllCaps(false);
            button.setContentDescription(getString(R.string.open_learning_site, domain));
            button.setOnClickListener(view -> openDomain(domain));
            root.addView(button, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        Button back = new Button(this);
        back.setText(R.string.back_to_apps);
        back.setAllCaps(false);
        back.setOnClickListener(view -> finish());
        root.addView(back);
    }

    private void openDomain(String domain) {
        String url = "https://" + domain + "/";
        GuardianWebsiteNavigationPolicy.Decision navigation = evaluateNavigation(url);
        if (navigation == GuardianWebsiteNavigationPolicy.Decision.BLOCK_NOT_APPROVED) {
            showBlockedMessage();
            return;
        }
        if (navigation == GuardianWebsiteNavigationPolicy.Decision.BLOCK_ACCESS_HOURS) {
            showWebsiteHoursClosed();
            return;
        }
        if (preferences.isWebsiteTimeLimitEnabled()
                && getWebsiteTimeRemainingMillis() == 0L) {
            showWebsiteTimeLimitReached();
            return;
        }
        if (preferences.isDailyTimeLimitEnabled()) {
            long remaining = GuardianTimeBudget.getRemainingMillis(preferences, usageStatsReader);
            if (remaining < 0L) {
                Toast.makeText(this, R.string.usage_access_required, Toast.LENGTH_LONG).show();
                return;
            }
            if (remaining == 0L) {
                showTimeLimitReached();
                return;
            }
        }

        showingPage = true;
        root.removeAllViews();

        Button sitesButton = new Button(this);
        sitesButton.setText(R.string.all_learning_sites);
        sitesButton.setAllCaps(false);
        sitesButton.setOnClickListener(view -> showDomainPicker());
        root.addView(sitesButton);

        if (webView == null) {
            webView = createWebView();
        } else if (webView.getParent() != null) {
            ((android.view.ViewGroup) webView.getParent()).removeView(webView);
        }
        root.addView(webView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        webView.loadUrl(url);
        startWebsiteUsageAccounting();
    }

    private void startWebsiteUsageAccounting() {
        if (!showingPage || usageAccountingActive
                || (!preferences.isDailyTimeLimitEnabled()
                && !preferences.isWebsiteTimeLimitEnabled()
                && !preferences.isWebsiteAccessWindowEnabled())) {
            return;
        }
        if (!preferences.isWebsiteAccessAllowedNow()) {
            showWebsiteHoursClosed();
            return;
        }
        if (preferences.isWebsiteTimeLimitEnabled()
                && getWebsiteTimeRemainingMillis() == 0L) {
            showWebsiteTimeLimitReached();
            return;
        }
        if (preferences.isDailyTimeLimitEnabled()) {
            if (!usageStatsReader.hasUsageAccess()) {
                showUsageAccessRequired();
                return;
            }
            long remaining = GuardianTimeBudget.getRemainingMillis(preferences, usageStatsReader);
            if (remaining <= 0L) {
                showTimeLimitReached();
                return;
            }
        }
        usageAccountingActive = true;
        usageSampleStart = SystemClock.elapsedRealtime();
        usageHandler.removeCallbacks(usageTicker);
        usageHandler.postDelayed(usageTicker, USAGE_CHECK_INTERVAL_MILLIS);
    }

    private void recordWebsiteUsageSlice() {
        if (!usageAccountingActive) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        long delta = Math.max(0L, now - usageSampleStart);
        usageSampleStart = now;
        if (preferences.isDailyTimeLimitEnabled() || preferences.isWebsiteTimeLimitEnabled()) {
            preferences.addWebsiteUsageMillis(delta);
        }
        if (!preferences.isWebsiteAccessAllowedNow()) {
            showWebsiteHoursClosed();
            return;
        }
        if (preferences.isWebsiteTimeLimitEnabled()
                && getWebsiteTimeRemainingMillis() == 0L) {
            showWebsiteTimeLimitReached();
            return;
        }
        if (preferences.isDailyTimeLimitEnabled()) {
            long remaining = GuardianTimeBudget.getRemainingMillis(preferences, usageStatsReader);
            if (remaining == 0L) {
                showTimeLimitReached();
            } else if (remaining < 0L) {
                showUsageAccessRequired();
            }
        }
    }

    private long getWebsiteTimeRemainingMillis() {
        if (!preferences.isWebsiteTimeLimitEnabled()) {
            return Long.MAX_VALUE;
        }
        return DailyTimeBudget.remainingWebsiteMillis(
                preferences.getWebsiteTimeLimitMinutes(),
                preferences.getWebsiteUsageMillisToday()
        );
    }

    private void stopWebsiteUsageAccounting() {
        usageHandler.removeCallbacks(usageTicker);
        if (usageAccountingActive
                && (preferences.isDailyTimeLimitEnabled() || preferences.isWebsiteTimeLimitEnabled())) {
            long now = SystemClock.elapsedRealtime();
            preferences.addWebsiteUsageMillis(Math.max(0L, now - usageSampleStart));
        }
        usageAccountingActive = false;
        usageSampleStart = 0L;
    }

    private void showTimeLimitReached() {
        stopWebsiteUsageAccounting();
        showingPage = false;
        if (webView != null) {
            webView.stopLoading();
            webView.loadUrl("about:blank");
        }
        root.removeAllViews();
        TextView message = new TextView(this);
        message.setText(R.string.daily_time_used);
        message.setTextSize(20f);
        message.setTextColor(Color.BLACK);
        message.setPadding(18, 24, 18, 24);
        root.addView(message);
        Button back = new Button(this);
        back.setText(R.string.back_to_apps);
        back.setAllCaps(false);
        back.setOnClickListener(view -> finish());
        root.addView(back);
    }

    private void showWebsiteTimeLimitReached() {
        stopWebsiteUsageAccounting();
        showingPage = false;
        if (webView != null) {
            webView.stopLoading();
            webView.loadUrl("about:blank");
        }
        root.removeAllViews();
        TextView message = new TextView(this);
        message.setText(R.string.website_time_limit_reached);
        message.setTextSize(20f);
        message.setTextColor(Color.BLACK);
        message.setPadding(18, 24, 18, 24);
        root.addView(message);
        Button back = new Button(this);
        back.setText(R.string.back_to_apps);
        back.setAllCaps(false);
        back.setOnClickListener(view -> finish());
        root.addView(back);
    }

    private void showWebsiteHoursClosed() {
        stopWebsiteUsageAccounting();
        showingPage = false;
        if (webView != null) {
            webView.stopLoading();
            webView.loadUrl("about:blank");
        }
        root.removeAllViews();
        TextView message = new TextView(this);
        message.setText(R.string.website_access_hours_closed);
        message.setTextSize(20f);
        message.setTextColor(Color.BLACK);
        message.setPadding(18, 24, 18, 24);
        root.addView(message);
        Button back = new Button(this);
        back.setText(R.string.back_to_apps);
        back.setAllCaps(false);
        back.setOnClickListener(view -> finish());
        root.addView(back);
    }

    private void showUsageAccessRequired() {
        stopWebsiteUsageAccounting();
        showingPage = false;
        if (webView != null) {
            webView.stopLoading();
            webView.loadUrl("about:blank");
        }
        root.removeAllViews();
        TextView message = new TextView(this);
        message.setText(R.string.usage_access_required);
        message.setTextSize(18f);
        message.setTextColor(Color.BLACK);
        message.setPadding(18, 24, 18, 24);
        root.addView(message);
        Button back = new Button(this);
        back.setText(R.string.back_to_apps);
        back.setAllCaps(false);
        back.setOnClickListener(view -> finish());
        root.addView(back);
    }

    private void configureServiceWorkerProtection() {
        // Service workers can outlive their WebView. Keep this process-global
        // callback bound only to application-scoped preferences, never this Activity.
        android.content.Context appContext = getApplicationContext();
        GuardianPreferences workerPreferences = new GuardianPreferences(appContext);
        ServiceWorkerController controller = ServiceWorkerController.getInstance();
        ServiceWorkerWebSettings workerSettings = controller.getServiceWorkerWebSettings();
        workerSettings.setAllowFileAccess(false);
        workerSettings.setAllowContentAccess(false);
        controller.setServiceWorkerClient(new ServiceWorkerClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebResourceRequest request) {
                return GuardianWebResourcePolicy.intercept(
                        request.getUrl().toString(),
                        request.isForMainFrame(),
                        workerPreferences);
            }
        });
    }

    WebView createWebView() {
        WebView view = new WebView(this);
        view.setContentDescription(getString(R.string.learning_site_page));
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setGeolocationEnabled(false);
        settings.setSafeBrowsingEnabled(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false);
        view.setWebChromeClient(createWebChromeClient());
        view.setWebViewClient(createWebViewClient());
        view.setDownloadListener(createDownloadListener());
        return view;
    }

    WebChromeClient createWebChromeClient() {
        return new WebChromeClient() {
            @Override
            public void onPermissionRequest(android.webkit.PermissionRequest request) {
                request.deny();
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(
                    String origin,
                    android.webkit.GeolocationPermissions.Callback callback
            ) {
                callback.invoke(origin, false, false);
            }

            @Override
            public boolean onCreateWindow(
                    WebView webView,
                    boolean isDialog,
                    boolean isUserGesture,
                    android.os.Message resultMsg
            ) {
                return false;
            }
        };
    }

    WebViewClient createWebViewClient() {
        return new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView webView, WebResourceRequest request) {
                // This callback runs off the UI thread. The shared policy only
                // reads parent preferences and returns a response, never UI.
                return GuardianWebResourcePolicy.intercept(
                        request.getUrl().toString(), request.isForMainFrame(), preferences);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView webView, WebResourceRequest request) {
                return shouldBlockNavigation(request.getUrl().toString(), false);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView webView, String url) {
                // Legacy WebView callback must enforce the same hours/host policy.
                return shouldBlockNavigation(url, false);
            }

            @Override
            public void onPageStarted(WebView webView, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(webView, url, favicon);
                if (shouldBlockNavigation(url, true)) {
                    webView.stopLoading();
                    webView.loadUrl("about:blank");
                }
            }

            @Override
            public void onReceivedSslError(WebView webView, SslErrorHandler handler, SslError error) {
                handler.cancel();
                Toast.makeText(LearningSitesActivity.this, R.string.website_certificate_error,
                        Toast.LENGTH_LONG).show();
            }
        };
    }

    DownloadListener createDownloadListener() {
        return (url, userAgent, contentDisposition, mimeType, contentLength) ->
                Toast.makeText(this, R.string.downloads_disabled, Toast.LENGTH_SHORT).show();
    }

    private GuardianWebsiteNavigationPolicy.Decision evaluateNavigation(String destination) {
        return GuardianWebsiteNavigationPolicy.evaluate(
                destination,
                preferences.getAllowedDomains(),
                preferences.isWebsiteSubdomainsAllowed(),
                preferences.isWebsiteAccessAllowedNow()
        );
    }

    private boolean shouldBlockNavigation(String destination, boolean redirect) {
        GuardianWebsiteNavigationPolicy.Decision decision = evaluateNavigation(destination);
        if (decision == GuardianWebsiteNavigationPolicy.Decision.ALLOW) {
            return false;
        }
        if (decision == GuardianWebsiteNavigationPolicy.Decision.BLOCK_ACCESS_HOURS) {
            Toast.makeText(this, R.string.website_access_hours_closed, Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this,
                    redirect ? R.string.website_redirect_blocked : R.string.blocked_site,
                    Toast.LENGTH_LONG).show();
        }
        return true;
    }

    private void showBlockedMessage() {
        Toast.makeText(this, R.string.blocked_site, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (showingPage) {
            startWebsiteUsageAccounting();
        }
    }

    @Override
    protected void onPause() {
        stopWebsiteUsageAccounting();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (showingPage && webView != null && webView.canGoBack()) {
            webView.goBack();
        } else if (showingPage) {
            showDomainPicker();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        stopWebsiteUsageAccounting();
        if (webView != null) {
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
