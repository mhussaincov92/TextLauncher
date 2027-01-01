package ademar.textlauncher.guardian;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Child-installation store for offline recovery-code verifier records.
 *
 * This database lives in noBackupFilesDir so Android backup/restore cannot
 * roll consumed codes back into an active state. It stores only the action,
 * random salt, verifier and consumption metadata; never the clear-text code.
 *
 * consume() takes an exclusive SQLite transaction, checks the verifier, marks
 * the record consumed, and commits before returning true. Callers may perform
 * the action only after this method returns true. A crash after commit but
 * before the action burns the code; that is intentionally fail-closed.
 *
 * This class does not expose a reset-PIN or Device Owner action and is not yet
 * connected to application UI.
 */
public final class GuardianOfflineRecoveryStore extends SQLiteOpenHelper {
    public static final String DATABASE_NAME = "little_guardian_offline_recovery.db";
    public static final int MAX_ACTIVE_PER_ACTION = 20;

    private static final int DATABASE_VERSION = 1;
    private static final String TABLE = "offline_recovery_codes";
    private static final String COLUMN_ID = "_id";
    private static final String COLUMN_ACTION = "action";
    private static final String COLUMN_SALT = "salt";
    private static final String COLUMN_VERIFIER = "verifier";
    private static final String COLUMN_CREATED_AT = "created_at";
    private static final String COLUMN_CONSUMED_AT = "consumed_at";

    private final Context appContext;
    private volatile boolean corruptionObserved;

    public GuardianOfflineRecoveryStore(Context context) {
        this(context, DATABASE_NAME);
    }

    /** Package-private database-name overload gives each instrumentation test an isolated file. */
    GuardianOfflineRecoveryStore(Context context, String databaseName) {
        super(applicationContext(context), databasePath(context, databaseName), null, DATABASE_VERSION);
        this.appContext = applicationContext(context);
    }

    private static Context applicationContext(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("Application context is required");
        }
        Context app = context.getApplicationContext();
        return app == null ? context : app;
    }

    private static String databasePath(Context context, String databaseName) {
        Context app = applicationContext(context);
        if (databaseName == null
                || !databaseName.matches("[A-Za-z0-9_.-]{1,80}")
                || ".".equals(databaseName)
                || "..".equals(databaseName)) {
            throw new IllegalArgumentException("Invalid recovery database name");
        }

        File directory = app.getNoBackupFilesDir();
        if (directory == null || (!directory.isDirectory() && !directory.mkdirs())) {
            throw new IllegalStateException("Could not create the private recovery storage directory");
        }
        return new File(directory, databaseName).getAbsolutePath();
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
        // Prefer a durable commit over a faster but weaker write setting.
        db.execSQL("PRAGMA synchronous=FULL");
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE + " ("
                + COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + COLUMN_ACTION + " TEXT NOT NULL CHECK (" + COLUMN_ACTION
                + " IN ('RESET_PARENT_PIN','RESTORE_NORMAL_USE')), "
                + COLUMN_SALT + " BLOB NOT NULL CHECK (length(" + COLUMN_SALT + ") = 16), "
                + COLUMN_VERIFIER + " BLOB NOT NULL CHECK (length(" + COLUMN_VERIFIER + ") = 32), "
                + COLUMN_CREATED_AT + " INTEGER NOT NULL, "
                + COLUMN_CONSUMED_AT + " INTEGER, "
                + "CHECK (" + COLUMN_CONSUMED_AT + " IS NULL OR " + COLUMN_CONSUMED_AT + " >= 0), "
                + "UNIQUE (" + COLUMN_ACTION + ", " + COLUMN_SALT + ", " + COLUMN_VERIFIER + ")"
                + ")");
        db.execSQL("CREATE INDEX offline_recovery_active_idx ON " + TABLE
                + " (" + COLUMN_ACTION + ", " + COLUMN_CONSUMED_AT + ")");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Never discard recovery state as an automatic "migration".
        throw new SQLiteException("Unsupported offline recovery database upgrade: "
                + oldVersion + " to " + newVersion);
    }

    @Override
    public void onDowngrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // A downgrade must not silently reactivate or delete credentials.
        throw new SQLiteException("Unsupported offline recovery database downgrade: "
                + oldVersion + " to " + newVersion);
    }

    @Override
    public void onCorruption(SQLiteDatabase db) {
        // Do not let SQLiteOpenHelper silently delete and recreate recovery state.
        // The caller receives a failure and must not perform an action.
        corruptionObserved = true;
    }

    /**
     * Atomically add a batch of verifier records. Either all records are stored
     * or none are. The same clear-text code cannot be reinserted with the same
     * salt/verifier pair because the database has a uniqueness constraint.
     */
    public synchronized void storeAll(List<GuardianOfflineRecoveryCode.Credential> credentials) {
        requireChildRole();
        if (credentials == null || credentials.isEmpty()) {
            throw new IllegalArgumentException("At least one recovery credential is required");
        }

        List<GuardianOfflineRecoveryCode.Credential> copy = new ArrayList<>(credentials.size());
        Map<GuardianOfflineRecoveryCode.Action, Integer> additions =
                new EnumMap<>(GuardianOfflineRecoveryCode.Action.class);
        for (GuardianOfflineRecoveryCode.Credential credential : credentials) {
            if (credential == null || credential.getAction() == null) {
                throw new IllegalArgumentException("Recovery credentials must have a valid action");
            }
            copy.add(credential);
            GuardianOfflineRecoveryCode.Action action = credential.getAction();
            additions.put(action, additions.containsKey(action) ? additions.get(action) + 1 : 1);
        }

        SQLiteDatabase db = writableDatabaseOrFail();
        boolean transactionStarted = false;
        try {
            db.beginTransaction();
            transactionStarted = true;
            verifyDatabaseIntegrity(db);

            for (Map.Entry<GuardianOfflineRecoveryCode.Action, Integer> entry : additions.entrySet()) {
                long existing = activeCount(db, entry.getKey());
                if (existing + entry.getValue() > MAX_ACTIVE_PER_ACTION) {
                    throw new StoreException("The recovery-code limit for this action has been reached");
                }
            }

            long createdAt = System.currentTimeMillis();
            for (GuardianOfflineRecoveryCode.Credential credential : copy) {
                ContentValues values = new ContentValues();
                values.put(COLUMN_ACTION, credential.getAction().name());
                values.put(COLUMN_SALT, credential.getSalt());
                values.put(COLUMN_VERIFIER, credential.getVerifier());
                values.put(COLUMN_CREATED_AT, createdAt);
                values.putNull(COLUMN_CONSUMED_AT);
                db.insertOrThrow(TABLE, null, values);
            }
            assertNoCorruption();
            db.setTransactionSuccessful();
        } catch (StoreException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new StoreException("Recovery credentials could not be stored; no kit was saved", failure);
        } finally {
            if (transactionStarted) {
                endTransactionOrFail(db);
            }
        }
    }

    public void store(GuardianOfflineRecoveryCode.Credential credential) {
        List<GuardianOfflineRecoveryCode.Credential> single = new ArrayList<>(1);
        single.add(credential);
        storeAll(single);
    }

    /**
     * Atomically consumes one active code. Returns false for a wrong code,
     * wrong action or already-consumed code. Storage problems throw StoreException.
     *
     * A true result means the consumed marker was committed before the caller
     * can continue. Do not execute the recovery action before receiving true.
     */
    public synchronized boolean consume(
            GuardianOfflineRecoveryCode.Action requestedAction, String candidate) {
        requireChildRole();
        if (requestedAction == null || candidate == null) return false;

        SQLiteDatabase db = writableDatabaseOrFail();
        boolean transactionStarted = false;
        try {
            // beginTransaction() obtains SQLite's exclusive write transaction,
            // serialising separate store instances/processes as well as threads.
            db.beginTransaction();
            transactionStarted = true;
            verifyDatabaseIntegrity(db);

            String[] columns = {
                    COLUMN_ID, COLUMN_ACTION, COLUMN_SALT, COLUMN_VERIFIER
            };
            String[] args = {requestedAction.name()};
            try (Cursor cursor = db.query(
                    TABLE, columns,
                    COLUMN_ACTION + " = ? AND " + COLUMN_CONSUMED_AT + " IS NULL",
                    args, null, null, COLUMN_ID + " ASC")) {
                while (cursor.moveToNext()) {
                    long id = cursor.getLong(0);
                    String storedAction = cursor.getString(1);
                    if (!requestedAction.name().equals(storedAction)) {
                        throw new StoreException("A recovery record has an invalid action");
                    }

                    byte[] salt = cursor.getBlob(2);
                    byte[] verifier = cursor.getBlob(3);
                    if (salt == null || salt.length != 16
                            || verifier == null || verifier.length != 32) {
                        throw new StoreException("A recovery record is damaged");
                    }

                    GuardianOfflineRecoveryCode.Credential credential;
                    try {
                        credential = GuardianOfflineRecoveryCode.Credential.fromStored(
                                requestedAction, salt, verifier);
                    } catch (IllegalArgumentException damagedRecord) {
                        throw new StoreException("A recovery record is damaged", damagedRecord);
                    }

                    if (GuardianOfflineRecoveryCode.matches(
                            credential, requestedAction, candidate)) {
                        ContentValues consumed = new ContentValues();
                        consumed.put(COLUMN_CONSUMED_AT, Math.max(1L, System.currentTimeMillis()));
                        int changed = db.update(
                                TABLE,
                                consumed,
                                COLUMN_ID + " = ? AND " + COLUMN_ACTION + " = ? AND "
                                        + COLUMN_CONSUMED_AT + " IS NULL",
                                new String[]{Long.toString(id), requestedAction.name()});
                        if (changed != 1) {
                            throw new StoreException("The recovery code could not be consumed exactly once");
                        }
                        assertNoCorruption();
                        db.setTransactionSuccessful();
                        return true;
                    }
                }
            }

            assertNoCorruption();
            db.setTransactionSuccessful();
            return false;
        } catch (StoreException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new StoreException("Recovery storage is unavailable; recovery was not authorised", failure);
        } finally {
            if (transactionStarted) {
                endTransactionOrFail(db);
            }
        }
    }

    /** Atomically disables every currently active code for an action. */
    public synchronized int revokeAll(GuardianOfflineRecoveryCode.Action action) {
        requireChildRole();
        if (action == null) throw new IllegalArgumentException("A recovery action is required");

        SQLiteDatabase db = writableDatabaseOrFail();
        boolean transactionStarted = false;
        try {
            db.beginTransaction();
            transactionStarted = true;
            verifyDatabaseIntegrity(db);

            ContentValues values = new ContentValues();
            values.put(COLUMN_CONSUMED_AT, Math.max(1L, System.currentTimeMillis()));
            int changed = db.update(
                    TABLE, values,
                    COLUMN_ACTION + " = ? AND " + COLUMN_CONSUMED_AT + " IS NULL",
                    new String[]{action.name()});

            assertNoCorruption();
            db.setTransactionSuccessful();
            return changed;
        } catch (StoreException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new StoreException("Recovery credentials could not be revoked", failure);
        } finally {
            if (transactionStarted) {
                endTransactionOrFail(db);
            }
        }
    }

    public synchronized int getActiveCount(GuardianOfflineRecoveryCode.Action action) {
        requireChildRole();
        if (action == null) throw new IllegalArgumentException("A recovery action is required");
        SQLiteDatabase db = readableDatabaseOrFail();
        try {
            verifyDatabaseIntegrity(db);
            assertNoCorruption();
            return (int) activeCount(db, action);
        } catch (StoreException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new StoreException("Recovery storage could not be read", failure);
        }
    }

    private static long activeCount(
            SQLiteDatabase db, GuardianOfflineRecoveryCode.Action action) {
        return DatabaseUtils.longForQuery(
                db,
                "SELECT COUNT(*) FROM " + TABLE + " WHERE "
                        + COLUMN_ACTION + " = ? AND " + COLUMN_CONSUMED_AT + " IS NULL",
                new String[]{action.name()});
    }

    private void verifyDatabaseIntegrity(SQLiteDatabase db) {
        assertNoCorruption();
        try (Cursor check = db.rawQuery("PRAGMA quick_check(1)", null)) {
            if (!check.moveToFirst() || !"ok".equalsIgnoreCase(check.getString(0))) {
                throw new StoreException("Recovery database integrity check failed");
            }
        }

        // Validate record semantics as well as SQLite page integrity.
        try (Cursor records = db.query(
                TABLE,
                new String[]{COLUMN_ACTION, COLUMN_SALT, COLUMN_VERIFIER, COLUMN_CREATED_AT, COLUMN_CONSUMED_AT},
                null, null, null, null, null)) {
            while (records.moveToNext()) {
                String action = records.getString(0);
                if (!GuardianOfflineRecoveryCode.Action.RESET_PARENT_PIN.name().equals(action)
                        && !GuardianOfflineRecoveryCode.Action.RESTORE_NORMAL_USE.name().equals(action)) {
                    throw new StoreException("Recovery database contains an unknown action");
                }
                byte[] salt = records.getBlob(1);
                byte[] verifier = records.getBlob(2);
                if (salt == null || salt.length != 16
                        || verifier == null || verifier.length != 32
                        || records.isNull(3)
                        || (!records.isNull(4) && records.getLong(4) < 0L)) {
                    throw new StoreException("Recovery database contains a damaged record");
                }
            }
        }
        assertNoCorruption();
    }

    private SQLiteDatabase writableDatabaseOrFail() {
        try {
            SQLiteDatabase db = getWritableDatabase();
            assertNoCorruption();
            return db;
        } catch (StoreException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new StoreException("Recovery database could not be opened; no action is authorised", failure);
        }
    }

    private SQLiteDatabase readableDatabaseOrFail() {
        try {
            SQLiteDatabase db = getReadableDatabase();
            assertNoCorruption();
            return db;
        } catch (StoreException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new StoreException("Recovery database could not be opened; no action is authorised", failure);
        }
    }

    private void requireChildRole() {
        GuardianPreferences preferences = new GuardianPreferences(appContext);
        if (preferences.getInstallRole(false) != GuardianInstallRole.Role.CHILD) {
            throw new StoreException("Offline recovery credentials are available only on the Child installation");
        }
    }

    private void assertNoCorruption() {
        if (corruptionObserved) {
            throw new StoreException("Recovery database corruption was detected; no action is authorised");
        }
    }

    private static void endTransactionOrFail(SQLiteDatabase db) {
        try {
            db.endTransaction();
        } catch (RuntimeException failure) {
            throw new StoreException("Recovery transaction did not commit safely", failure);
        }
    }

    @Override
    public synchronized void close() {
        super.close();
    }

    public static final class StoreException extends IllegalStateException {
        StoreException(String message) {
            super(message);
        }

        StoreException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
