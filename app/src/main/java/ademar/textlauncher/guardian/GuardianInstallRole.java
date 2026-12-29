package ademar.textlauncher.guardian;

/**
 * Resolves the installation role without ever guessing that an old or damaged
 * installation should become a Parent Key installation.
 */
public final class GuardianInstallRole {
    private static final String STORED_CHILD = "child";
    private static final String STORED_PARENT = "parent";

    private GuardianInstallRole() { }

    public enum Role {
        UNSELECTED(null),
        CHILD(STORED_CHILD),
        PARENT(STORED_PARENT);

        private final String storedValue;

        Role(String storedValue) {
            this.storedValue = storedValue;
        }

        String getStoredValue() {
            return storedValue;
        }
    }

    /**
     * A Home selection is legacy evidence only when this package was actually
     * updated after its original installation. A fresh installation can be
     * selected as Home before its first app launch; it must still receive the
     * Child/Parent role choice. If package timestamps cannot be read, callers
     * fail safe by treating the Home selection as legacy.
     */
    public static boolean isLegacyHomeSelection(boolean currentlySelectedAsHome,
                                                long firstInstallTime,
                                                long lastUpdateTime) {
        if (!currentlySelectedAsHome) {
            return false;
        }
        if (firstInstallTime <= 0L || lastUpdateTime <= 0L) {
            return true;
        }
        return lastUpdateTime != firstInstallTime;
    }

    /**
     * An explicit Child choice wins. Legacy child data always resolves to CHILD,
     * even if a conflicting Parent marker is present. Otherwise, an explicit
     * Parent choice wins, and an upgraded Home selection migrates to CHILD. Only a genuinely new
     * installation with no child evidence is offered the role selector.
     */
    public static Role resolve(String storedValue, boolean legacyChildData,
                               boolean currentlySelectedAsHome) {
        if (STORED_CHILD.equals(storedValue)) {
            return Role.CHILD;
        }
        // Legacy child settings are stronger evidence than a conflicting or
        // corrupted Parent marker. Parent selection is never valid on top of
        // an installation that already contains child-control state.
        if (legacyChildData) {
            return Role.CHILD;
        }
        if (STORED_PARENT.equals(storedValue)) {
            return Role.PARENT;
        }
        if (currentlySelectedAsHome) {
            return Role.CHILD;
        }
        return Role.UNSELECTED;
    }
}
