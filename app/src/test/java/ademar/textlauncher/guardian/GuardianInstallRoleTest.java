package ademar.textlauncher.guardian;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class GuardianInstallRoleTest {
    @Test
    public void freshInstallWithoutHistoryNeedsAnExplicitChoice() {
        assertEquals(GuardianInstallRole.Role.UNSELECTED,
                GuardianInstallRole.resolve(null, false, false));
    }

    @Test
    public void legacyChildDataMigratesToChildRole() {
        assertEquals(GuardianInstallRole.Role.CHILD,
                GuardianInstallRole.resolve(null, true, false));
    }

    @Test
    public void existingHomeSelectionMigratesToChildRole() {
        assertEquals(GuardianInstallRole.Role.CHILD,
                GuardianInstallRole.resolve(null, false, true));
    }

    @Test
    public void freshInstallSelectedAsHomeStillNeedsRoleChoice() {
        assertFalse(GuardianInstallRole.isLegacyHomeSelection(true, 1000L, 1000L));
    }

    @Test
    public void upgradedExistingHomeSelectionMigratesToChild() {
        assertTrue(GuardianInstallRole.isLegacyHomeSelection(true, 1000L, 2000L));
    }

    @Test
    public void unavailableInstallTimestampsFailSafeToLegacyChild() {
        assertTrue(GuardianInstallRole.isLegacyHomeSelection(true, 0L, 0L));
    }

    @Test
    public void nonHomeInstallationDoesNotMigrateFromHomeEvidence() {
        assertFalse(GuardianInstallRole.isLegacyHomeSelection(false, 1000L, 2000L));
    }

    @Test
    public void explicitChildChoiceIsPreserved() {
        assertEquals(GuardianInstallRole.Role.CHILD,
                GuardianInstallRole.resolve("child", false, false));
    }

    @Test
    public void explicitParentChoiceIsPreserved() {
        assertEquals(GuardianInstallRole.Role.PARENT,
                GuardianInstallRole.resolve("parent", false, false));
    }

    @Test
    public void damagedRoleWithLegacyDataFailsSafeToChild() {
        assertEquals(GuardianInstallRole.Role.CHILD,
                GuardianInstallRole.resolve("unexpected", true, false));
    }

    @Test
    public void damagedRoleWithoutHistoryNeverDefaultsToParent() {
        assertEquals(GuardianInstallRole.Role.UNSELECTED,
                GuardianInstallRole.resolve("unexpected", false, false));
    }

    @Test
    public void explicitParentRoleIsNotOverwrittenByHomeEvidence() {
        assertEquals(GuardianInstallRole.Role.PARENT,
                GuardianInstallRole.resolve("parent", false, true));
    }

    @Test
    public void conflictingParentRoleWithLegacyChildDataFailsSafeToChild() {
        assertEquals(GuardianInstallRole.Role.CHILD,
                GuardianInstallRole.resolve("parent", true, true));
    }
}
