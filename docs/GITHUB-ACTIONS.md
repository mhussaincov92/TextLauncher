# GitHub Actions validation

Little Guardian uses the Android build-and-test workflow in `.github/workflows/android.yml`.

## When it runs

The workflow runs automatically for pushes to branches and for pull requests. It also declares a manual `workflow_dispatch` trigger, which can be started from GitHub's Actions interface by an authorised maintainer.

## What it checks

The current workflow uses one GitHub-hosted Ubuntu job to:

1. Set up Java 17, the Android SDK and Gradle.
2. Run the JVM unit-test suite and assemble the debug APK.
3. Boot an Android 12 / API 31 emulator.
4. Run the Android instrumentation suite at the normal font scale.
5. Repeat the instrumentation suite at 1.3× font scale.
6. Upload instrumentation reports even when tests fail, then upload the debug APK when the earlier steps succeed.

The instrumentation suite is an automated emulator gate, not a replacement for manual TalkBack/SandFly and physical-device validation.

## Queue policy

Runs are grouped by Git reference so emulator boots for the same branch do not compete with one another.

- `cancel-in-progress: false` means a new push does not cancel the run that is already executing.
- `queue: max` allows up to 100 pending runs in that concurrency group. GitHub's default is one pending run; a later pending run would replace the older pending run.
- Runs in the same group execute one at a time. Once the 100-run pending limit is reached, additional queued runs are cancelled by GitHub.
- Queueing preserves runs for commits; it does not make a test result apply to a later commit. Each run still tests the exact commit shown on its run page.

This lets focused commits continue while an emulator job is running without throwing away the already-running validation or silently replacing the earlier queued validation.

## Evidence to retain

- The run page identifies the exact commit, workflow result and job.
- Job logs show the failing step and emulator test progress.
- The `android-instrumentation-reports` artifact contains test reports/results and is uploaded with `if: always()`.
- The `little-guardian-debug-apk` artifact is the installable debug build from a successful build/test path.

Do not weaken assertions to make CI green. Fix the cause, keep the failing reports, and let the automatic push workflow validate the resulting commit.
