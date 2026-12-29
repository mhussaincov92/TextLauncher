# Little Guardian first-run setup wizard

## Purpose and status

This document is the design contract for Little Guardian's first-run setup. It describes the exact parent journey, the words shown on screen, what gets saved, what changes Android, and the safety checks required before the wizard is released.

**Implementation status:** the seven-step wizard, Home-role preparation, next-boot detection, local draft persistence, Usage Access verification, review and finish are implemented. An expanded Android 12 regression and stress suite is exercising validation, permission, reboot, persistence, rotation and repeated-finish paths. Release readiness still depends on a clean CI run and manual screen-reader testing on the target tablet.

The experience should feel like Android's own device setup: friendly, guided, predictable, and easy to resume. A parent should not need to understand Android terms such as "Device Owner", "UsageStats", "package", or "launcher".

## The journey at a glance

There are two parts:

1. A short preparation screen after installing the APK. The parent chooses Little Guardian as the Home app and is told to restart using Android's power menu. The app does not reboot or shut down the tablet.
2. The full setup wizard appears the next time the tablet starts, after the parent has selected Little Guardian as Home.

The Home app is the main screen shown when the parent or child returns to the tablet's Home screen. Android provides a Home-selection settings page for this choice. Little Guardian must open that Android page and let the parent make the choice; an ordinary APK cannot silently make itself the default Home app.

## Part A — after installation, before restart

### Screen A1 — ready for first-time setup

**Title**

> Little Guardian is ready for first-time setup.
>
> Welcome!

**Message**

> The Little Guardian setup wizard will begin the next time your tablet starts up.
>
> Restart your tablet using its power menu when ready.

**Buttons**

- Choose Little Guardian as the Home app
- How do I restart my tablet?

**Short explanation, shown before Android Settings opens**

> The Home app is the main screen you see when you go to the Home screen. Choose Little Guardian so it can show the setup wizard after your next restart.

The first button opens Android's Home selection settings. When the parent returns, Little Guardian checks whether Android now resolves the Home screen to Little Guardian. If it cannot confirm that choice, it must say so and offer to open Home settings again. It must not claim that setup is ready.

The preparation step stores the current boot count only after the Home choice is confirmed. On the next launch, the wizard starts only when Android reports a later boot count. If the device cannot provide a reliable boot count, show a clear recovery message and do not pretend that a restart was detected.

**No forced restart.** The parent leaves the app and restarts from the tablet's own power menu when convenient.

## Part B — first boot after preparation

The wizard has one main action per screen. Show a readable position such as "Step 2 of 7 — Accessibility and speech", a short explanation, and clearly named Back and Next buttons. Do not rely on pictures, colour, swiping, or gestures to explain progress.

### Step 1 — welcome

**Title**

> Welcome to Little Guardian

**Message**

> We'll set up this tablet together.
>
> We'll choose which apps your child can see, make a secret parent number, and decide whether to use time limits.
>
> You can stop and come back later. Your choices stay on this tablet.

**Important scope note**

> Little Guardian gives your child a simpler home screen and can control its own learning browser. Some stronger controls need a separate Android setup later. We'll tell you clearly before anything changes.

**Buttons:** Next; Leave setup for later.

### Step 2 — keep speech and accessibility working

**Title**

> Make sure the tablet can speak to you

**Message**

> Do you use TalkBack, SandFly, or another screen reader? Leave it switched on.
>
> Little Guardian does not turn off your screen reader or change your speaking voice. eSpeak-NG is a voice engine; TalkBack and SandFly are screen readers. They can work together.
>
> You can carry on now. You do not need to change anything here.

**Buttons:** Next; Open Android accessibility settings.

Opening Android settings is optional. Returning to the wizard must preserve the current step. Never require the parent to turn off a screen reader to continue. Do not select or replace the Android text-to-speech engine.

### Step 3 — make a parent PIN

**Title**

> Make your secret parent number

**Message**

> Choose a number that only you know. You will use it when you want to change Little Guardian's settings.
>
> Use 6 to 12 numbers. Try not to use an easy number such as 123456 or a birthday.

**Fields**

- New parent PIN
- Type the same PIN again

**Buttons:** Save parent PIN; Back.

Check that both entries match and contain 6 to 12 digits. Show the error beside the field that needs fixing. Do not move to the next screen if they do not match.

Save only a salted password hash, never the plain PIN. This write is to Little Guardian's private app storage. It does not change Android settings. If the parent closes the wizard after this point, the saved PIN remains available when setup is resumed. Other choices stay in a separate draft until the parent confirms the review screen.

### Step 4 — choose the apps your child may open

**Title**

> Which apps may your child use?

**Message**

> Here are the apps on this tablet.
>
> Tick an app to let your child see and open it from the Little Guardian home screen. Leave an app unticked if you do not want it shown there.
>
> You can change this list later in Parent settings.

Use one properly labelled checkbox per app. Speak the app's visible name, its checked state, and its position. Do not select apps automatically. Exclude Little Guardian itself and any detected accessibility or text-to-speech service from the selectable list.

**Buttons:** Save app choices; Back.

The app list is saved as a draft while the wizard is in progress. It is not sent to Android's device-management service at this stage.

**Important truth:** hiding an app from Little Guardian's home screen is not the same as blocking it everywhere on the tablet. Full app blocking needs the separate device-management stage described at the end.

### Step 5 — choose learning websites (optional)

**Title**

> Add learning websites

**Message**

> You can add websites that you trust, such as a school learning site.
>
> Only websites you add here will appear in Little Guardian's built-in learning browser.
>
> This does not block websites opened inside other apps.

**Field**

- Website addresses, one per line

Accept host names such as \`www.example.org\`. Validate every entry before saving. Explain which address is wrong and keep the other entries so the parent does not have to start again. Normalize hosts using the existing allowlist validator.

**Buttons:** Save websites; Skip for now; Back.

The website list controls Little Guardian's own browser only. Never describe it as whole-tablet internet filtering.

### Step 6 — decide whether to count app time (optional)

**Title**

> Would you like a daily app-time limit?

**Message**

> You can give your child one shared amount of time each day for approved apps and Little Guardian's learning browser.
>
> To count app time, Android asks you to give Little Guardian permission to see which app is open and for how long. This lets it count time; it does not let Little Guardian read messages, photos, or what your child types.
>
> You can leave this off and set it up later.

**Choices**

- No daily app-time limit for now
- Set a daily allowance

If the parent chooses a limit, show a clearly labelled minutes field and validate a whole number from 1 to 1440. Explain that this is the combined allowance for approved apps and the learning browser, not a separate allowance for each app.

Only after the parent chooses a limit should the wizard offer:

**Button:** Open Android Usage Access settings.

The parent must switch on Little Guardian in Android Settings. On return, check the actual permission again. Do not assume it was granted because the settings page was opened.

If permission is not granted, show:

> Usage Access is still off. Your daily app-time limit cannot count app use yet. You can go back and try again, or leave the limit off for now.

Offer two real choices: Open settings again; Leave the daily app-time limit off for now.

The separate learning-browser-only timer and browser access hours do not need Usage Access. They can be configured later in Parent settings so the first setup does not become a long form.

### Step 7 — check everything

**Title**

> Let's check your choices

Read back, in plain words:

- Parent PIN: created (never display the digits).
- Apps allowed: list the selected app names and the total.
- Learning websites: list the saved hosts, or say none were added.
- Daily app-time limit: show the number of minutes, or say it is off.
- Usage Access: show "Allowed" or "Not allowed yet".
- Home app: show whether Little Guardian is still selected, where Android allows it to be checked.

**Buttons:** Finish setup; Back to change something.

Do not hide incomplete items. If the parent selected a daily limit but did not grant Usage Access, the review must explain that the limit is not active and require the parent to either grant access or leave that limit off before finishing.

### Finish — ready

**Title**

> Little Guardian is ready

**Message**

> Your choices have been saved on this tablet.
>
> Little Guardian is now your Home screen. Your child will see the apps you approved here.
>
> Important: the tablet has not been fully locked down. Stronger app blocking needs a separate Android device-management setup. We have not switched that on.

The last paragraph must be adjusted to the actual device-management state. Never say that apps are blocked, the tablet is locked, or protected child mode is active unless the relevant Android policy was successfully applied and verified.

**Button:** Go to Little Guardian.

## What is saved, and what changes Android?

This distinction is essential. The parent must never be surprised by a system change.

| Parent action | What happens | Where it is saved |
|---|---|---|
| Choose Little Guardian as Home | Android's own Home-selection screen opens. The parent chooses Little Guardian. | Android system setting, changed only by the parent's choice. |
| Create parent PIN | Little Guardian stores a salted PIN hash. | Little Guardian's private storage. |
| Choose allowed apps | Saves the package names as a local draft, then as final settings when setup is finished. | Little Guardian's private storage. |
| Add learning websites | Validates and saves approved website hosts. | Little Guardian's private storage. |
| Choose a daily app-time limit | Saves the chosen number locally. The timer remains inactive until Usage Access is actually granted. | Little Guardian's private storage. |
| Grant Usage Access | Android Settings opens. The parent switches on the permission. Little Guardian checks it again when the parent returns. | Android special app-access setting. |
| Finish setup | Commits the reviewed settings locally. | Little Guardian's private storage. |
| Start protected child mode | A separate, clearly explained parent action may apply Device Owner policies. It is not part of first-run setup. | Android device-management policies. |

The wizard's draft progress and the finished local settings must use separate keys or storage areas. Pressing Next must not accidentally activate device-management policies. The final local settings should be committed together in one checked preference write. If the commit fails, remain on the review screen and explain that nothing was finished.

## Device-management changes are not part of first-run setup

The existing \`GuardianDevicePolicy.enableChildMode()\` method changes Android policy. It can suspend apps, set a persistent Home handler, change the lock-task allowlist, hide the status bar, block uninstalling Little Guardian, and add user restrictions. It also clears the accessibility-service allowlist so screen readers are not prohibited.

These changes are too consequential to hide inside an ordinary onboarding step. The first-run wizard must not:

- run the Device Owner provisioning command;
- call \`enableChildMode()\`;
- suspend or block any app;
- hide the status bar;
- restrict Android Settings, users, installation, or factory reset;
- change the allowed accessibility services;
- force a Home app choice without the parent's Android Settings action.

A separate parent-led protected-mode flow must explain every effect, verify that a recovery route works, and ask for a final confirmation before applying policy.

## Safety and bug-prevention rules

1. **Save progress after each screen.** If Android kills the app, the tablet restarts, or the parent changes to Settings, reopen the wizard at the last completed step.
2. **Use draft settings.** Until the review screen is confirmed, do not replace the final approved-app, website, or time-limit settings.
3. **Check every Android round trip.** Opening Home settings or Usage Access settings is not proof that the parent made the change. Check the real state after the parent returns.
4. **Never silently retry a rejected permission.** Explain the problem and offer to open the correct Android page again.
5. **Validate before saving.** Reject malformed PINs, mismatched PINs, invalid website hosts, empty or invalid minute values, and stale app package names with an explanation close to the field.
6. **Do not rely on transient screen state.** The current step, draft app choices, draft websites, and timer choice must survive process death and rotation.
7. **Make Back safe.** Going back must not erase later answers without telling the parent. If a change makes a previous answer invalid, explain exactly what needs attention.
8. **Use one action per button.** Do not combine "Next", permission requests, and device-policy changes into one tap.
9. **Accessibility is part of every screen.** Use visible field labels, meaningful hints, logical TalkBack focus order, large touch targets, scalable text, hardware-keyboard navigation, and no colour-only messages. Never put a conflicting \`contentDescription\` on an editable field.
10. **Do not claim protection that is not active.** The Home screen app list, Usage Access, browser allowlist, and Device Owner enforcement are different controls. Report each one separately.

## Existing Device Owner recovery issue found during the audit

The audit found that the previous child-mode pause/recovery path did not explicitly undo the uninstall block for Little Guardian or the persistent Home handler, and one try/catch could stop the remaining cleanup after an exception. The current branch now attempts to reverse both settings and attempts each cleanup independently. This is a code correction, not proof that Device Owner recovery works on a real device.

Before protected child mode is offered as a finished feature, run dedicated Device Owner recovery tests on a disposable emulator or test device. The app must report incomplete recovery instead of quietly claiming success. This is separate from the first-run wizard and is not permission to test Device Owner on the parent's everyday tablet.

## Required automated and manual tests

### State and interruption tests

- Fresh install opens the preparation screen, not the old one-off PIN dialog.
- Choosing a different Home app does not arm the wizard.
- Selecting Little Guardian as Home arms setup but does not start the wizard in the same boot.
- The wizard opens only after a later boot is detected.
- If boot count is unavailable or unchanged, show a safe explanation and keep setup recoverable.
- Killing the process at every step restores the same step and draft answers.
- Rotation, Back, opening Android Settings, and returning do not lose progress.
- Finishing twice does not duplicate, reset, or corrupt settings.
- Updating an already configured install does not launch the fresh-install wizard over existing parent settings.

### Data and permission tests

- Invalid or mismatched PINs are not saved.
- The PIN is never stored as plain text.
- Unapproved app packages and protected speech/accessibility packages cannot enter the approved list.
- Invalid website hosts are rejected without losing valid draft entries.
- Time values are bounded from 1 to 1440 minutes.
- Choosing a timer but declining Usage Access leaves the timer off and clearly marked as not active.
- Granting Usage Access is confirmed by querying Android after returning from Settings.
- The Home choice is checked after returning from Home settings.
- The final local settings are committed together; a failed write leaves the wizard on review.

### Accessibility tests

Run Espresso AccessibilityChecks on every wizard screen. Test TalkBack focus order, content spoken for checkbox checked states, field labels, error announcements, Back and Next button names, keyboard Tab/Enter, 1.3 and larger font scales, scrolling, portrait and landscape, and process restoration. Manual TalkBack, SandFly, and eSpeak-NG testing on the Android 12 Unisoc tablet remains mandatory before release.

### Device Owner recovery tests

Use a disposable emulator or dedicated test device only. Verify that each policy set by protected mode is removed when the parent pauses or recovers it, even if one cleanup operation throws an exception. Test reboot recovery and emergency/system UI access. Do not use the everyday Unisoc tablet for initial Device Owner experiments.

## Wording rules

- Say "app" rather than "package".
- Say "the main screen" before using the term "Home app".
- Say "let Little Guardian see which app is open and for how long" rather than "grant UsageStats permission".
- Say "switch this on in Android Settings" rather than "grant special access".
- Explain what changes, why it is needed, and what happens if the parent says no.
- Use short paragraphs and one main decision per screen.
- Buttons say what they do: "Save app choices", "Open Android Usage Access settings", "Leave the limit off for now". Avoid vague labels such as "OK", "Proceed", or "Allow" when a clearer action is possible.
- Use a calm, respectful tone. Never call the parent silly, foolish, or incapable. The experience should be simple without being patronising.


## Reference material used

- [Android onboarding guidance](https://developer.android.com/design/ui/mobile/guides/patterns/onboarding) — clear language, collect only essential information, explain permission reasons.
- [Android permission-request guidance](https://developer.android.com/training/permissions/requesting) — ask in context, allow cancellation, and continue safely when a permission is declined.
- [Android Home selection setting](https://developer.android.com/reference/android/provider/Settings#ACTION_HOME_SETTINGS) — the system page for choosing the default Home app.
- [Android DevicePolicyManager reference](https://developer.android.com/reference/android/app/admin/DevicePolicyManager) — device-owner policy and recovery APIs.
- [Google Family Link parent controls](https://support.google.com/families/answer/16398726?hl=en-GB) — a real-world example of separate app approval and daily screen-time controls.
