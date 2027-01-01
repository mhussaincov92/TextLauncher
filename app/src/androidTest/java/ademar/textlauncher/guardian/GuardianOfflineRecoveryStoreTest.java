package ademar.textlauncher.guardian;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class GuardianOfflineRecoveryStoreTest {
    private Context context;
    private String databaseName;
    private GuardianOfflineRecoveryStore store;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        GuardianPreferences preferences = new GuardianPreferences(context);
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.CHILD));
        databaseName = "offline-recovery-test-" + UUID.randomUUID() + ".db";
        store = newStore();
    }

    @After
    public void tearDown() {
        if (store != null) store.close();
        File database = new File(context.getNoBackupFilesDir(), databaseName);
        new File(database.getAbsolutePath() + "-journal").delete();
        new File(database.getAbsolutePath() + "-wal").delete();
        new File(database.getAbsolutePath() + "-shm").delete();
        database.delete();
    }

    private GuardianOfflineRecoveryStore newStore() {
        return new GuardianOfflineRecoveryStore(context, databaseName);
    }

    private GuardianOfflineRecoveryCode.IssuedCode issue(
            GuardianOfflineRecoveryCode.Action action) {
        return GuardianOfflineRecoveryCode.issue(action);
    }

    @Test
    public void validRecoveryCodeIsCommittedAsConsumedBeforeItCanBeUsedAgain() {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                issue(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        String code = issued.takeCodeForDisplay();
        store.store(issued.getCredential());

        assertEquals(1, store.getActiveCount(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN));
        assertTrue(store.consume(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN, code));
        assertEquals(0, store.getActiveCount(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN));
        assertFalse(store.consume(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN, code));
    }

    @Test
    public void wrongActionAndWrongCodeDoNotConsumeTheStoredCredential() {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                issue(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        String code = issued.takeCodeForDisplay();
        store.store(issued.getCredential());

        assertFalse(store.consume(GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE, code));
        assertFalse(store.consume(
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN, code + "A"));
        assertEquals(1, store.getActiveCount(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN));
        assertTrue(store.consume(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN, code));
    }

    @Test
    public void consumedStateSurvivesClosingAndReopeningTheDatabase() {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                issue(GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE);
        String code = issued.takeCodeForDisplay();
        store.store(issued.getCredential());
        assertTrue(store.consume(GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE, code));

        store.close();
        store = newStore();

        assertEquals(0, store.getActiveCount(GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE));
        assertFalse(store.consume(GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE, code));
    }

    @Test
    public void concurrentAttemptsCanConsumeTheSameCodeOnlyOnce() throws Exception {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                issue(GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE);
        String code = issued.takeCodeForDisplay();
        store.store(issued.getCredential());

        GuardianOfflineRecoveryStore secondStore = newStore();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Boolean> first = executor.submit(() -> {
                ready.countDown();
                assertTrue(start.await(10, TimeUnit.SECONDS));
                return store.consume(GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE, code);
            });
            Future<Boolean> second = executor.submit(() -> {
                ready.countDown();
                assertTrue(start.await(10, TimeUnit.SECONDS));
                return secondStore.consume(GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE, code);
            });

            assertTrue("Both attempts should reach the starting gate",
                    ready.await(10, TimeUnit.SECONDS));
            start.countDown();

            int successes = (first.get(20, TimeUnit.SECONDS) ? 1 : 0)
                    + (second.get(20, TimeUnit.SECONDS) ? 1 : 0);
            assertEquals("Only one transaction may consume a code", 1, successes);
            assertEquals(0, store.getActiveCount(GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE));
        } finally {
            start.countDown();
            executor.shutdownNow();
            secondStore.close();
        }
    }

    @Test
    public void storeBatchIsAllOrNothingAndEnforcesAnActiveCodeLimit() {
        List<GuardianOfflineRecoveryCode.Credential> batch = new ArrayList<>();
        for (int i = 0; i < GuardianOfflineRecoveryStore.MAX_ACTIVE_PER_ACTION; i++) {
            batch.add(issue(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN).getCredential());
        }
        store.storeAll(batch);
        assertEquals(GuardianOfflineRecoveryStore.MAX_ACTIVE_PER_ACTION,
                store.getActiveCount(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN));

        GuardianOfflineRecoveryCode.IssuedCode extra =
                issue(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        assertThrows(GuardianOfflineRecoveryStore.StoreException.class,
                () -> store.store(extra.getCredential()));
        assertEquals(GuardianOfflineRecoveryStore.MAX_ACTIVE_PER_ACTION,
                store.getActiveCount(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN));
    }

    @Test
    public void revokingAnActionDisablesAllItsActiveCodes() {
        GuardianOfflineRecoveryCode.IssuedCode first =
                issue(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        GuardianOfflineRecoveryCode.IssuedCode second =
                issue(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        store.storeAll(java.util.Arrays.asList(first.getCredential(), second.getCredential()));

        assertEquals(2, store.revokeAll(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN));
        assertEquals(0, store.getActiveCount(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN));
        assertFalse(store.consume(
                GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN,
                first.takeCodeForDisplay()));
    }

    @Test
    public void parentRoleCannotReadOrConsumeChildRecoveryCodes() {
        store.close();
        store = null;
        GuardianPreferences preferences = new GuardianPreferences(context);
        assertTrue(preferences.selectInstallRole(GuardianInstallRole.Role.PARENT));
        GuardianOfflineRecoveryStore parentStore = newStore();
        try {
            assertThrows(GuardianOfflineRecoveryStore.StoreException.class,
                    () -> parentStore.getActiveCount(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN));
            assertThrows(GuardianOfflineRecoveryStore.StoreException.class,
                    () -> parentStore.consume(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN, "not-a-code"));
        } finally {
            parentStore.close();
        }
    }

    @Test
    public void databaseIsCreatedInsideAndroidsNoBackupDirectory() {
        store.getActiveCount(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        File database = new File(context.getNoBackupFilesDir(), databaseName);
        assertTrue("Recovery verifier database must be outside backup storage", database.isFile());
    }

    @Test
    public void corruptDatabaseFailsClosedInsteadOfAuthorisingOrResettingState() throws Exception {
        GuardianOfflineRecoveryCode.IssuedCode issued =
                issue(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN);
        String code = issued.takeCodeForDisplay();
        store.store(issued.getCredential());
        store.close();

        File database = new File(context.getNoBackupFilesDir(), databaseName);
        try (FileOutputStream output = new FileOutputStream(database, false)) {
            output.write("not a valid sqlite recovery database".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            output.getFD().sync();
        }
        store = newStore();

        assertThrows(GuardianOfflineRecoveryStore.StoreException.class,
                () -> store.consume(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN, code));
    }

    @Test
    public void duplicateVerifierBatchRollsBackEveryInsert() {
        GuardianOfflineRecoveryCode.Credential credential =
                issue(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN).getCredential();

        assertThrows(GuardianOfflineRecoveryStore.StoreException.class,
                () -> store.storeAll(java.util.Arrays.asList(credential, credential)));
        assertEquals(0, store.getActiveCount(GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN));
    }

    @Test
    public void databaseNameCannotEscapeTheNoBackupDirectory() {
        assertThrows(IllegalArgumentException.class,
                () -> new GuardianOfflineRecoveryStore(context, "../outside.db"));
        assertThrows(IllegalArgumentException.class,
                () -> new GuardianOfflineRecoveryStore(context, "/tmp/outside.db"));
    }
}
