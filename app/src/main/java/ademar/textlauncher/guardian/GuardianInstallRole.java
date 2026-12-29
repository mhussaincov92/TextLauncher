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
     * Explicit valid choices win. Otherwise, any legacy child data or current
     * Home selection migrates the installation to CHILD. Only a genuinely new
     * installation with no child evidence is offered the role selector.
     */
    public static Role resolve(String storedValue, boolean legacyChildData,
                               boolean currentlySelectedAsHome) {
        if (STORED_CHILD.equals(storedValue)) {
            return Role.CHILD;
        }
        if (STORED_PARENT.equals(storedValue)) {
            return Role.PARENT;
        }
        if (legacyChildData || currentlySelectedAsHome) {
            return Role.CHILD;
        }
        return Role.UNSELECTED;
    }
}
