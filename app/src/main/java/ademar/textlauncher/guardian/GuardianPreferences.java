package ademar.textlauncher.guardian;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.time.LocalDate;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Private, offline-only parent settings. No network or account is involved. */
public final class GuardianPreferences {
    private static final String FILE = "little_guardian_parent_settings";
    private static final String KEY_INSTALL_ROLE = "installation_role";
    private static final String KEY_PIN_SALT = "parent_pin_salt";
    private static final String KEY_PIN_HASH = "parent_pin_hash";
    private static final String KEY_PIN_FAILURES = "pin_failures";
    private static final String KEY_PIN_LOCKOUT = "pin_lockout_until";
    private static final String KEY_ALLOWED_APPS = "approved_app_packages";
    private static final String KEY_ALLOWED_DOMAINS = "approved_domains";
    private static final String KEY_WEBSITE_ALLOW_SUBDOMAINS = "website_allow_subdomains";
    private static final String KEY_CHILD_MODE = "child_mode_enabled";
    private static final String KEY_POLICY_RECOVERY_REQUIRED = "policy_recovery_required";
    private static final String KEY_POLICY_TRANSITION_PENDING = "policy_transition_pending";
    private static final String KEY_SETUP_DISMISSED = "setup_dismissed";
    private static final String KEY_SETUP_PREPARED = "setup_prepared";
    private static final String KEY_SETUP_BOOT_COUNT = "setup_prepared_boot_count";
    private static final String KEY_SETUP_BOOT_DETECTED = "setup_boot_detected";
    private static final String KEY_SETUP_ACTIVE = "setup_active";
    private static final String KEY_SETUP_COMPLETED = "setup_completed";
    private static final String KEY_SETUP_STEP = "setup_step";
    private static final String KEY_SETUP_DRAFT_APPS = "setup_draft_apps";
    private static final String KEY_SETUP_DRAFT_WEBSITES = "setup_draft_websites";
    private static final String KEY_SETUP_DRAFT_DAILY_ENABLED = "setup_draft_daily_enabled";
    private static final String KEY_SETUP_DRAFT_DAILY_MINUTES = "setup_draft_daily_minutes";
    private static final String KEY_DAILY_LIMIT_ENABLED = "daily_limit_enabled";
    private static final String KEY_DAILY_LIMIT_MINUTES = "daily_limit_minutes";
    private static final String KEY_WEBSITE_USAGE_DATE = "website_usage_date";
    private static final String KEY_WEBSITE_USAGE_MILLIS = "website_usage_millis";
    private static final String KEY_EXTRA_TIME_DATE = "extra_time_date";
    private static final String KEY_EXTRA_TIME_MINUTES = "extra_time_minutes";
    private static final String KEY_WEBSITE_LIMIT_ENABLED = "website_time_limit_enabled";
    private static final String KEY_WEBSITE_LIMIT_MINUTES = "website_time_limit_minutes";
    private static final String KEY_WEBSITE_WINDOW_ENABLED = "website_access_window_enabled";
    private static final String KEY_WEBSITE_WINDOW_START = "website_access_window_start";
    private static final String KEY_WEBSITE_WINDOW_END = "website_access_window_end";
    private static final int PIN_ITERATIONS = 120_000;
    private static final int PIN_BITS = 256;
    private static final long LOCKOUT_MILLIS = 30_000L;

    private final SharedPreferences preferences;

    public GuardianPreferences(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }


    /**
     * Returns the persisted role, migrating an existing child installation when
     * child preferences already exist or Android currently resolves this app as Home.
     * A migration write failure still returns CHILD for this process; it must never
     * expose the role chooser or default a legacy installation to Parent mode.
     */
    private String readStoredInstallRole() {
        try {
            return preferences.getString(KEY_INSTALL_ROLE, null);
        } catch (ClassCastException corruptedValue) {
            // A wrong-typed role marker is damaged data, not a startup failure.
            // Legacy Child settings are still detected independently below.
            return null;
        }
    }

    public synchronized GuardianInstallRole.Role getInstallRole(boolean currentlySelectedAsHome) {
        String stored = readStoredInstallRole();
        GuardianInstallRole.Role resolved = GuardianInstallRole.resolve(
                stored, hasLegacyChildData(), currentlySelectedAsHome);
        if (resolved == GuardianInstallRole.Role.CHILD
                && !GuardianInstallRole.Role.CHILD.getStoredValue().equals(stored)) {
            preferences.edit().putString(KEY_INSTALL_ROLE,
                    GuardianInstallRole.Role.CHILD.getStoredValue()).commit();
        }
        return resolved;
    }

    /**
     * Saves the first explicit role choice. Roles cannot be silently switched.
     * A Parent role is refused when legacy child settings are present.
     */
    public synchronized boolean selectInstallRole(GuardianInstallRole.Role role) {
        if (role == null || role == GuardianInstallRole.Role.UNSELECTED) {
            return false;
        }
        // Check legacy state before trusting a previously stored Parent
        // marker. A contradictory Parent marker must never bless child data.
        if (role == GuardianInstallRole.Role.PARENT && hasLegacyChildData()) {
            return false;
        }
        String stored = readStoredInstallRole();
        if (GuardianInstallRole.Role.CHILD.getStoredValue().equals(stored)
                || GuardianInstallRole.Role.PARENT.getStoredValue().equals(stored)) {
            return stored.equals(role.getStoredValue());
        }
        return preferences.edit()
                .putString(KEY_INSTALL_ROLE, role.getStoredValue())
                .commit();
    }

    private boolean hasLegacyChildData() {
        for (String key : preferences.getAll().keySet()) {
            if (!KEY_INSTALL_ROLE.equals(key)) {
                // This preference file belonged only to the child/parent-controls
                // implementation before installation roles existed.
                return true;
            }
        }
        return false;
    }

    public boolean isParentPinConfigured() {
        return preferences.contains(KEY_PIN_SALT) && preferences.contains(KEY_PIN_HASH);
    }

    public void setParentPin(String pin) {
        if (pin == null || !pin.matches("[0-9]{6,12}")) {
            throw new IllegalArgumentException("Parent PIN must contain 6 to 12 digits");
        }
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        byte[] hash = derivePinHash(pin, salt);
        preferences.edit()
                .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString(KEY_PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
                .remove(KEY_PIN_FAILURES)
                .remove(KEY_PIN_LOCKOUT)
                .apply();
    }

    public boolean verifyParentPin(String pin) {
        if (!isParentPinConfigured() || pin == null || !pin.matches("[0-9]{6,12}")) {
            return false;
        }
        long lockoutUntil = readPinLockoutUntil();
        if (System.currentTimeMillis() < lockoutUntil) {
            return false;
        }

        // Treat damaged persisted credentials as an invalid PIN, never as a
        // reason to crash the parent screen or accept a partial hash.
        byte[] salt = readPinBytes(KEY_PIN_SALT, 16);
        byte[] expected = readPinBytes(KEY_PIN_HASH, 32);
        if (salt == null || expected == null) {
            return false;
        }

        byte[] actual = derivePinHash(pin, salt);
        boolean matches = MessageDigest.isEqual(expected, actual);

        if (matches) {
            preferences.edit().remove(KEY_PIN_FAILURES).remove(KEY_PIN_LOCKOUT).apply();
        } else {
            recordPinFailure();
        }
        return matches;
    }

    private byte[] readPinBytes(String key, int expectedLength) {
        try {
            String encoded = preferences.getString(key, null);
            if (encoded == null) {
                return null;
            }
            byte[] decoded = Base64.decode(encoded, Base64.NO_WRAP);
            return decoded.length == expectedLength ? decoded : null;
        } catch (ClassCastException | IllegalArgumentException corruptedValue) {
            return null;
        }
    }

    private long readPinLockoutUntil() {
        try {
            return preferences.getLong(KEY_PIN_LOCKOUT, 0L);
        } catch (ClassCastException corruptedValue) {
            // A malformed lockout marker must never remove the retry delay.
            long lockoutUntil = System.currentTimeMillis() + LOCKOUT_MILLIS;
            preferences.edit()
                    .putLong(KEY_PIN_LOCKOUT, lockoutUntil)
                    .putInt(KEY_PIN_FAILURES, 0)
                    .apply();
            return lockoutUntil;
        }
    }

    private void recordPinFailure() {
        int failures;
        try {
            failures = preferences.getInt(KEY_PIN_FAILURES, 0);
            if (failures < 0) {
                failures = 4;
            }
        } catch (ClassCastException corruptedValue) {
            // Treat a damaged counter as the threshold's final failed attempt.
            failures = 4;
        }

        if (failures >= 4) {
            preferences.edit()
                    .putLong(KEY_PIN_LOCKOUT, System.currentTimeMillis() + LOCKOUT_MILLIS)
                    .putInt(KEY_PIN_FAILURES, 0)
                    .apply();
        } else {
            preferences.edit().putInt(KEY_PIN_FAILURES, failures + 1).apply();
        }
    }

    public long getPinLockoutRemainingMillis() {
        long lockoutUntil = readPinLockoutUntil();
        long now = System.currentTimeMillis();
        return lockoutUntil > now ? lockoutUntil - now : 0L;
    }

    private static byte[] derivePinHash(String pin, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, PIN_ITERATIONS, PIN_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not protect the parent PIN", exception);
        } finally {
            spec.clearPassword();
        }
    }

    public Set<String> getApprovedAppPackages() {
        Set<String> stored = preferences.getStringSet(KEY_ALLOWED_APPS, Collections.<String>emptySet());
        return new HashSet<>(stored);
    }

    public void setApprovedAppPackages(Collection<String> packageNames) {
        Set<String> safeCopy = new HashSet<>();
        if (packageNames != null) {
            for (String name : packageNames) {
                if (name != null && !name.trim().isEmpty()) {
                    safeCopy.add(name.trim());
                }
            }
        }
        preferences.edit().putStringSet(KEY_ALLOWED_APPS, safeCopy).apply();
    }

    public Set<String> getAllowedDomains() {
        Set<String> stored = preferences.getStringSet(KEY_ALLOWED_DOMAINS, Collections.<String>emptySet());
        return new HashSet<>(stored);
    }

    public void setAllowedDomains(Collection<String> domains) {
        Set<String> normalized = new HashSet<>();
        if (domains != null) {
            for (String domain : domains) {
                String safeDomain = GuardianWebsiteAllowlist.normalizeDomain(domain);
                if (safeDomain == null) {
                    throw new IllegalArgumentException("Invalid website host: " + domain);
                }
                normalized.add(safeDomain);
            }
        }
        preferences.edit().putStringSet(KEY_ALLOWED_DOMAINS, normalized).apply();
    }

    public boolean isWebsiteSubdomainsAllowed() {
        return preferences.getBoolean(KEY_WEBSITE_ALLOW_SUBDOMAINS, true);
    }

    public void setWebsiteSubdomainsAllowed(boolean allowed) {
        preferences.edit().putBoolean(KEY_WEBSITE_ALLOW_SUBDOMAINS, allowed).apply();
    }

    public boolean isDailyTimeLimitEnabled() {
        return preferences.getBoolean(KEY_DAILY_LIMIT_ENABLED, false);
    }

    public void setDailyTimeLimitEnabled(boolean enabled) {
        preferences.edit().putBoolean(KEY_DAILY_LIMIT_ENABLED, enabled).apply();
    }

    public int getDailyLimitMinutes() {
        return preferences.getInt(KEY_DAILY_LIMIT_MINUTES, 60);
    }

    public void setDailyLimitMinutes(int minutes) {
        if (minutes < 1 || minutes > 1440) {
            throw new IllegalArgumentException("Daily allowance must be from 1 to 1440 minutes");
        }
        preferences.edit().putInt(KEY_DAILY_LIMIT_MINUTES, minutes).apply();
    }

    /** Returns the local calendar date used for daily allowance resets. */
    private static String todayKey() {
        return LocalDate.now().toString();
    }

    private int ensureExtraTimeForDate(String today) {
        String savedDay = preferences.getString(KEY_EXTRA_TIME_DATE, "");
        int storedMinutes = preferences.getInt(KEY_EXTRA_TIME_MINUTES, 0);
        int current = DailyTimeBudget.extraTimeMinutesForDate(savedDay, today, storedMinutes);
        if (!today.equals(savedDay)) {
            preferences.edit()
                    .putString(KEY_EXTRA_TIME_DATE, today)
                    .putInt(KEY_EXTRA_TIME_MINUTES, 0)
                    .apply();
        }
        return current;
    }

    /** Extra minutes granted by a parent, automatically expired on the next local date. */
    public synchronized int getExtraTimeMinutesToday() {
        return ensureExtraTimeForDate(todayKey());
    }

    /** Adds minutes to today's existing grant; at most 24 extra hours per local day. */
    public synchronized int addExtraTimeMinutesToday(int minutes) {
        String today = todayKey();
        int current = ensureExtraTimeForDate(today);
        int total = DailyTimeBudget.addExtraTimeMinutes(current, minutes);
        preferences.edit()
                .putString(KEY_EXTRA_TIME_DATE, today)
                .putInt(KEY_EXTRA_TIME_MINUTES, total)
                .apply();
        return total;
    }

    public boolean isWebsiteTimeLimitEnabled() {
        return preferences.getBoolean(KEY_WEBSITE_LIMIT_ENABLED, false);
    }

    public void setWebsiteTimeLimitEnabled(boolean enabled) {
        preferences.edit().putBoolean(KEY_WEBSITE_LIMIT_ENABLED, enabled).apply();
    }

    public int getWebsiteTimeLimitMinutes() {
        int stored = preferences.getInt(KEY_WEBSITE_LIMIT_MINUTES, 60);
        return Math.max(1, Math.min(1440, stored));
    }

    public void setWebsiteTimeLimitMinutes(int minutes) {
        if (minutes < 1 || minutes > 1440) {
            throw new IllegalArgumentException("Website time allowance must be from 1 to 1440 minutes");
        }
        preferences.edit().putInt(KEY_WEBSITE_LIMIT_MINUTES, minutes).apply();
    }

    public boolean isWebsiteAccessWindowEnabled() {
        return preferences.getBoolean(KEY_WEBSITE_WINDOW_ENABLED, false);
    }

    public void setWebsiteAccessWindowEnabled(boolean enabled) {
        if (enabled) {
            WebsiteAccessWindow.validate(
                    getWebsiteAccessWindowStartMinutes(),
                    getWebsiteAccessWindowEndMinutes()
            );
        }
        preferences.edit().putBoolean(KEY_WEBSITE_WINDOW_ENABLED, enabled).apply();
    }

    public int getWebsiteAccessWindowStartMinutes() {
        int stored = preferences.getInt(KEY_WEBSITE_WINDOW_START, 8 * 60);
        return Math.max(0, Math.min(1439, stored));
    }

    public int getWebsiteAccessWindowEndMinutes() {
        int stored = preferences.getInt(KEY_WEBSITE_WINDOW_END, 20 * 60);
        return Math.max(0, Math.min(1439, stored));
    }

    public void setWebsiteAccessWindow(int startMinutes, int endMinutes) {
        WebsiteAccessWindow.validate(startMinutes, endMinutes);
        preferences.edit()
                .putInt(KEY_WEBSITE_WINDOW_START, startMinutes)
                .putInt(KEY_WEBSITE_WINDOW_END, endMinutes)
                .putBoolean(KEY_WEBSITE_WINDOW_ENABLED, true)
                .apply();
    }

    /** Checks the current device-local wall clock, including overnight windows. */
    public boolean isWebsiteAccessAllowedNow() {
        if (!isWebsiteAccessWindowEnabled()) {
            return true;
        }
        java.time.LocalTime localTime = java.time.LocalTime.now();
        int currentMinutes = localTime.getHour() * 60 + localTime.getMinute();
        try {
            return WebsiteAccessWindow.isAllowedAt(
                    getWebsiteAccessWindowStartMinutes(),
                    getWebsiteAccessWindowEndMinutes(),
                    currentMinutes
            );
        } catch (IllegalArgumentException exception) {
            // If persisted values are damaged, fail closed rather than opening the browser.
            return false;
        }
    }

    private void ensureWebsiteUsageIsForToday() {
        String today = todayKey();
        String savedDay = preferences.getString(KEY_WEBSITE_USAGE_DATE, "");
        if (!today.equals(savedDay)) {
            preferences.edit()
                    .putString(KEY_WEBSITE_USAGE_DATE, today)
                    .putLong(KEY_WEBSITE_USAGE_MILLIS, 0L)
                    .apply();
        }
    }

    public synchronized long getWebsiteUsageMillisToday() {
        ensureWebsiteUsageIsForToday();
        return Math.max(0L, preferences.getLong(KEY_WEBSITE_USAGE_MILLIS, 0L));
    }

    public synchronized void addWebsiteUsageMillis(long deltaMillis) {
        if (deltaMillis <= 0L) {
            return;
        }
        ensureWebsiteUsageIsForToday();
        long current = Math.max(0L, preferences.getLong(KEY_WEBSITE_USAGE_MILLIS, 0L));
        long next = Math.min(86_400_000L, current + deltaMillis);
        preferences.edit().putLong(KEY_WEBSITE_USAGE_MILLIS, next).apply();
    }

    public boolean isChildModeEnabled() {
        return preferences.getBoolean(KEY_CHILD_MODE, false);
    }

    public void setChildModeEnabled(boolean enabled) {
        preferences.edit().putBoolean(KEY_CHILD_MODE, enabled).apply();
    }

    /** Write-ahead record for multi-call Device Owner policy changes. */
    public boolean beginChildModeActivation() {
        return preferences.edit()
                .putBoolean(KEY_CHILD_MODE, false)
                .putBoolean(KEY_POLICY_TRANSITION_PENDING, true)
                .putBoolean(KEY_POLICY_RECOVERY_REQUIRED, true)
                .commit();
    }

    /** Publish child mode only after every platform policy has been applied. */
    public boolean completeChildModeActivation() {
        return preferences.edit()
                .putBoolean(KEY_CHILD_MODE, true)
                .putBoolean(KEY_POLICY_TRANSITION_PENDING, false)
                .putBoolean(KEY_POLICY_RECOVERY_REQUIRED, false)
                .commit();
    }

    /** Write-ahead record for best-effort rollback to ordinary device use. */
    public boolean beginPolicyRecovery() {
        return preferences.edit()
                .putBoolean(KEY_CHILD_MODE, false)
                .putBoolean(KEY_POLICY_TRANSITION_PENDING, true)
                .putBoolean(KEY_POLICY_RECOVERY_REQUIRED, true)
                .commit();
    }

    /** Failed rollback remains visible for a deliberate parent retry. */
    public boolean finishPolicyRecovery(boolean recovered) {
        return preferences.edit()
                .putBoolean(KEY_CHILD_MODE, false)
                .putBoolean(KEY_POLICY_TRANSITION_PENDING, false)
                .putBoolean(KEY_POLICY_RECOVERY_REQUIRED, !recovered)
                .commit();
    }

    public boolean isPolicyTransitionPending() {
        return preferences.getBoolean(KEY_POLICY_TRANSITION_PENDING, false);
    }

    /** True when Android reported that one or more child-mode policies still need recovery. */
    public boolean isPolicyRecoveryRequired() {
        return preferences.getBoolean(KEY_POLICY_RECOVERY_REQUIRED, false);
    }

    public void setPolicyRecoveryRequired(boolean required) {
        preferences.edit().putBoolean(KEY_POLICY_RECOVERY_REQUIRED, required).apply();
    }

    public boolean isFirstRunSetupPending() {
        return !isSetupCompleted() && !isSetupDismissed()
                && (!isParentPinConfigured() || isSetupPrepared() || isSetupActive());
    }

    public boolean isSetupDismissed() {
        return preferences.getBoolean(KEY_SETUP_DISMISSED, false);
    }

    /** Abandon setup without deleting the PIN or any already-saved parent choices. */
    public boolean dismissFirstRunSetup() {
        return preferences.edit()
                .putBoolean(KEY_SETUP_DISMISSED, true)
                .putBoolean(KEY_SETUP_PREPARED, false)
                .putBoolean(KEY_SETUP_BOOT_DETECTED, false)
                .putBoolean(KEY_SETUP_ACTIVE, false)
                .putInt(KEY_SETUP_STEP, 0)
                .remove(KEY_SETUP_BOOT_COUNT)
                .remove(KEY_SETUP_DRAFT_APPS)
                .remove(KEY_SETUP_DRAFT_WEBSITES)
                .remove(KEY_SETUP_DRAFT_DAILY_ENABLED)
                .remove(KEY_SETUP_DRAFT_DAILY_MINUTES)
                .commit();
    }

    public boolean isSetupPrepared() {
        return preferences.getBoolean(KEY_SETUP_PREPARED, false);
    }

    public boolean isSetupActive() {
        return preferences.getBoolean(KEY_SETUP_ACTIVE, false);
    }

    public boolean isSetupCompleted() {
        return preferences.getBoolean(KEY_SETUP_COMPLETED, false);
    }

    public int getSetupStep() {
        return Math.max(0, Math.min(6, preferences.getInt(KEY_SETUP_STEP, 0)));
    }

    public boolean markSetupPrepared(int bootCount) {
        return preferences.edit()
                .putBoolean(KEY_SETUP_PREPARED, true)
                .putBoolean(KEY_SETUP_DISMISSED, false)
                .putInt(KEY_SETUP_BOOT_COUNT, bootCount)
                .putBoolean(KEY_SETUP_BOOT_DETECTED, false)
                .putBoolean(KEY_SETUP_ACTIVE, false)
                .putInt(KEY_SETUP_STEP, 0)
                .commit();
    }

    public void markSetupBootDetected() {
        if (isSetupPrepared() && !isSetupCompleted()) {
            preferences.edit().putBoolean(KEY_SETUP_BOOT_DETECTED, true).commit();
        }
    }

    public boolean activateSetupAfterBoot(int currentBootCount) {
        if (isSetupCompleted() || !isSetupPrepared()) {
            return false;
        }
        if (isSetupActive()) {
            return true;
        }
        int preparedBootCount = preferences.getInt(KEY_SETUP_BOOT_COUNT, -1);
        boolean laterBoot = currentBootCount >= 0 && preparedBootCount >= 0
                && currentBootCount > preparedBootCount;
        boolean bootBroadcastSeen = preferences.getBoolean(KEY_SETUP_BOOT_DETECTED, false);
        if (!laterBoot && !bootBroadcastSeen) return false;
        return preferences.edit()
                .putBoolean(KEY_SETUP_ACTIVE, true)
                .putInt(KEY_SETUP_STEP, 0)
                .commit();
    }

    public void setSetupStep(int step) {
        if (step < 0 || step > 6) throw new IllegalArgumentException("Setup step must be from 0 to 6");
        preferences.edit().putInt(KEY_SETUP_STEP, step).commit();
    }

    public Set<String> getSetupDraftApps() {
        Set<String> stored = preferences.getStringSet(KEY_SETUP_DRAFT_APPS, Collections.<String>emptySet());
        return new HashSet<>(stored);
    }

    public void setSetupDraftApps(Collection<String> packageNames) {
        Set<String> copy = new HashSet<>();
        if (packageNames != null) {
            for (String name : packageNames) {
                if (name != null && !name.trim().isEmpty()) copy.add(name.trim());
            }
        }
        preferences.edit().putStringSet(KEY_SETUP_DRAFT_APPS, copy).apply();
    }

    public String getSetupDraftWebsites() {
        return preferences.getString(KEY_SETUP_DRAFT_WEBSITES, "");
    }

    public void setSetupDraftWebsites(String websites) {
        preferences.edit().putString(KEY_SETUP_DRAFT_WEBSITES, websites == null ? "" : websites).apply();
    }

    public boolean isSetupDraftDailyLimitEnabled() {
        return preferences.getBoolean(KEY_SETUP_DRAFT_DAILY_ENABLED, false);
    }

    public void setSetupDraftDailyLimitEnabled(boolean enabled) {
        preferences.edit().putBoolean(KEY_SETUP_DRAFT_DAILY_ENABLED, enabled).apply();
    }

    public int getSetupDraftDailyLimitMinutes() {
        return Math.max(1, Math.min(1440, preferences.getInt(KEY_SETUP_DRAFT_DAILY_MINUTES, 60)));
    }

    public void setSetupDraftDailyLimitMinutes(int minutes) {
        if (minutes < 1 || minutes > 1440) {
            throw new IllegalArgumentException("Daily allowance must be from 1 to 1440 minutes");
        }
        preferences.edit().putInt(KEY_SETUP_DRAFT_DAILY_MINUTES, minutes).apply();
    }

    public boolean finishFirstRunSetup(
            Collection<String> approvedPackages,
            Collection<String> domains,
            boolean dailyLimitEnabled,
            int dailyLimitMinutes) {
        // A repeated Finish action must never replace an already committed setup
        // with cleared draft values from the now-completed wizard.
        if (isSetupCompleted()) {
            return true;
        }
        if (!isParentPinConfigured()
                || (dailyLimitEnabled && (dailyLimitMinutes < 1 || dailyLimitMinutes > 1440))) {
            return false;
        }

        Set<String> appCopy = new HashSet<>();
        if (approvedPackages != null) {
            for (String name : approvedPackages) {
                if (name != null && !name.trim().isEmpty()) appCopy.add(name.trim());
            }
        }
        Set<String> domainCopy = new HashSet<>();
        if (domains != null) {
            for (String domain : domains) {
                String normalized = GuardianWebsiteAllowlist.normalizeDomain(domain);
                if (normalized == null) return false;
                domainCopy.add(normalized);
            }
        }

        return preferences.edit()
                .putStringSet(KEY_ALLOWED_APPS, appCopy)
                .putStringSet(KEY_ALLOWED_DOMAINS, domainCopy)
                .putBoolean(KEY_DAILY_LIMIT_ENABLED, dailyLimitEnabled)
                .putInt(KEY_DAILY_LIMIT_MINUTES, dailyLimitEnabled ? dailyLimitMinutes : getDailyLimitMinutes())
                .putBoolean(KEY_SETUP_COMPLETED, true)
                .putBoolean(KEY_SETUP_DISMISSED, false)
                .putBoolean(KEY_SETUP_ACTIVE, false)
                .putInt(KEY_SETUP_STEP, 0)
                .remove(KEY_SETUP_DRAFT_APPS)
                .remove(KEY_SETUP_DRAFT_WEBSITES)
                .remove(KEY_SETUP_DRAFT_DAILY_ENABLED)
                .remove(KEY_SETUP_DRAFT_DAILY_MINUTES)
                .commit();
    }
}
