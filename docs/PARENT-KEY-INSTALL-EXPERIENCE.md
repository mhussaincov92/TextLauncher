# Parent Key installation experience — architecture decision

## Decision

Do not create a separately listed companion product for the first Android release.

Use **one Little Guardian Android APK with two mutually exclusive installation roles**:

- **Child's device** — the existing launcher, setup wizard, parent controls and child-mode features.
- **Parent's phone** — a small Parent Key screen for pairing, reviewing requests, authenticating the parent and signing approvals.

The parent installs the same Little Guardian APK once, chooses **Parent's phone**, and pairs it with the child's installation. No account, cloud service, network connection, subscription or second app listing is required. The Parent Key screen is a separate app mode, not the launcher screen.

A program on the parent device is still required for dynamic QR challenge signing. A standard camera can recognise a QR code and display its text, but cannot safely hold the paired private key, authenticate an adult for each request, sign the exact requested action and return a cryptographic response. The QR itself must not contain a master PIN or reusable unlock token.

## Binding product decision: one app, two roles

This is the agreed **two-in-one Little Guardian mechanism**. Ship one Android APK, under one application ID, with two mutually exclusive roles selected on a genuinely new installation:

- **Child's device** starts the existing launcher and child setup.
- **Parent's phone** starts the compact Parent Key experience.

It is one installation package and one download, not two apps bundled together and not a separate companion-app product. The parent can install exactly the same APK from the same download source as the child's device. Parent Key functionality belongs to a separate, isolated mode within that installed app.

Do not change this decision by introducing a second Android app listing, separate companion APK or second package identity for the initial Android release without an explicit product decision.

## Why not use only the phone camera or a generic QR scanner?

The child QR contains a fresh nonce, device identity, counter and one requested action. The parent must sign all of those fields with the paired private key after a clear approval step. The child's device then verifies the signature and consumes the request once.

The camera is only a transport. It is not the authorisation system. A generic scanner can at most copy the challenge text; it cannot create a trusted signature unless it is paired with a signing application that holds the private key.

## One APK, separated roles

- Keep one application ID and one release/download for Android.
- Add an installation-role choice before either child setup or Parent Key setup on a genuinely new installation.
- Existing Little Guardian installations with saved child setup/PIN state must migrate as **Child's device**. Never show a surprise role selector during an upgrade.
- Store the selected role in a dedicated installation-profile preference. Keep child settings and parent signing-key metadata in separate preference files / stores.
- On the parent role, route the launcher icon directly to Parent Key. Do not start the child launcher, first-run wizard, usage monitor, VPN, Device Owner or Home-role setup.
- Disable the child Home activity component while in parent role. Re-enable it only after a deliberate, confirmed role reset that clears/rotates the relevant pairing material. The parent role must not accidentally become the phone's default Home app.
- On the child role, retain the existing Home activity and first-run wizard unchanged.
- Parent Key mode must not request Usage Access, VPN permission, notification permissions, Device Owner activation or launcher/Home privileges. Request camera access only when the parent explicitly opens the scanner.
- Use the existing protocol core in both roles. On the parent phone, generate the private key in Android Keystore. On the child device, store the paired public key and durable anti-replay state.
- Parent Key should open as a compact, plainly labelled screen. The first screen offers Pair a child device, Scan a request and View/revoke paired child devices. It should not resemble a second full launcher or expose the child's controls.

This provides the "one app" experience without giving the child installation access to the parent's private key: Android application data and Keystore keys are separate on each physical installation.

## Installation-role implementation status

The first role-model batch adds a persisted `CHILD` / `PARENT` choice and a pure role-resolution policy. Home-based migration distinguishes a genuinely fresh package from an upgraded installation using Android's first-install and last-update timestamps.

- An installation with existing child preferences migrates to \`CHILD\`.
- An existing installation already selected as the Android Home app migrates to `CHILD` when package metadata shows it has been updated since its original install, even if its preference file is empty. A genuinely fresh install still receives the role selector even if someone selects it as Home before first launch. If Android cannot report the install timestamps, migration fails safe to `CHILD`.
- A consistent explicit stored role is preserved. If a `PARENT` marker conflicts with legacy child settings, the resolver fails safe to `CHILD`.
- Missing or damaged role data never silently becomes \`PARENT\`.
- A new Parent selection is refused while legacy child settings exist.
- A saved role cannot be silently changed through the role-selection method.

The visible first-install role selector and initial routing are now added to the feature branch; automatic CI validation is pending.

- \`GuardianInstallRoleActivity\` shows two clearly named choices on a genuinely fresh installation.
- The Child choice routes into the existing \`Activity\` and its existing setup flow. The existing child Home component is kept enabled.
- The Parent choice saves the Parent role, disables the child Home activity component, and opens \`ParentKeyActivity\`. The ordinary app icon remains available through the existing launcher entry.
- The main child \`Activity\` resolves the role before it creates \`GuardianDevicePolicy\` or \`GuardianUsageStatsReader\`. A Parent installation is routed away before those child-only helpers are initialised.
- The boot receiver now processes child setup and VPN status only for the Child role. Parent-mode boot does not create child setup or VPN preference state.
- The first Parent Key screen is an honest placeholder. It explains that pairing and signed QR approvals are not available yet; it has no fake scanner or inactive approval controls.
- Instrumentation tests cover accessible role choices, both role-selection routes, app-icon entry into fresh, Child and Parent installations, direct Child Home launch attempts while Parent or unselected, direct Parent Key launch attempts while Child or unselected, Parent Key and Child activity recreation, chooser recreation, repeated Parent app-icon launches, Child Home-component state, existing-PIN migration, conflicting/corrupt and wrong-typed role storage, Parent and unselected boot isolation, ignored unrelated boot broadcasts, and fail-safe boot handling for a wrong-typed role marker. The adversarial checklist adds process-death, unexpected-route and repeated-entry release checks.

This does **not** implement Keystore signing, supervised pairing, QR scanning, durable replay protection, role reset or lost-parent-phone recovery. Do not enable Device Owner based on this initial Parent Key screen.

## Pairing and first use

1. Install Little Guardian on the child's Android device and select **Child's device**.
2. Install that same APK on the parent's Android phone and select **Parent's phone**.
3. Start pairing on the child device. It displays a short-lived pairing QR and spoken instructions.
4. The parent scans it. Both devices display/speak the same short confirmation phrase and device description.
5. The parent authenticates locally and confirms. The parent's key is generated on that phone and the public key is registered on the child.
6. Each side displays a clear success message and a way to test a harmless signed request before enabling recovery.

The full pairing protocol is not implemented yet. A QR carrying an untrusted public key is not sufficient proof of parental identity. The pairing ceremony must be authorised by the existing child PIN or a separately established physical recovery credential, and both devices must confirm the same pairing transcript before the key is committed.

## Lost or replaced parent phone

The first paired phone cannot be the only way out. Before enabling parent-key recovery for Device Owner use, design a separate emergency recovery kit of random, one-use codes (or another explicitly selected offline custody method). Store only verifiers on the child installation; show each code only once; make the code action-scoped and single-use; and give the parent a way to revoke a lost phone after recovery.

Do not make a static QR, repeated PIN, ordinary text file or cloud account the recovery master. A printed offline recovery kit is a backup path, not a replacement for a fresh per-action parent signature.

## Accessibility and ease of use

- TalkBack/SandFly announces every step, device name, requested action, approval and failure.
- The camera scanner must have a labelled open/close control, spoken scanning instructions and a vibration/audio cue when a code is recognised.
- Before signing, show and speak the exact request. For example: "Reset the parent PIN on Majid's child's device" or "Restore normal phone use on this device."
- Approval and Cancel must both be obvious, separately labelled and keyboard reachable. Do not auto-approve after a successful scan.
- A typed, one-use recovery method is required when scanning is unavailable. It must not be a reusable short PIN.
- Keep text scalable and provide a calm, non-timed explanation on failure.

## Parent-phone authentication compatibility

Android's key-authentication APIs have different capabilities by OS version. On Android 11 (API 30) and later, Keystore can require authentication for every cryptographic use and can accept either strong biometrics or the device credential. On Android 9–10 (API 28–29), AndroidX Biometric does not support combining strong biometrics and device credential for a crypto-backed prompt; device-credential-only crypto prompts are also unavailable before API 30. Older supported versions therefore need an enrolled compatible strong biometric for this signing design.

Do not silently weaken the key to "authenticated at any time in the last few minutes" or remove authentication because a phone lacks a supported biometric. At setup, check the actual available authenticators and explain whether this phone can be used as a Parent Key. A parent phone that cannot meet the required per-signature authentication policy must use the separately designed one-use emergency recovery kit, or not be enrolled as a signing phone.

Hardware backing is also a capability to inspect, not an assumption. Report whether Android says the authentication/key operation is secure-hardware enforced or StrongBox-backed where those APIs are available. A software-backed key may be clearly identified as a lower-assurance configuration; whether it is accepted for emergency restoration must be a deliberate policy decision, not an invisible downgrade.

The first Android implementation should target API 30+ for device-credential fallback and retain a strong-biometric path for compatible older Android phones. Physical tests must include at least one device with biometric authentication, one device using device credential, and a device where no acceptable authenticator is enrolled.

## Platform scope

The single-APK decision covers Android parent phones first. The wire protocol remains platform-neutral, but an iPhone cannot install an Android APK. iPhone support would require a separately built iOS app or a rigorously assessed alternative; do not pretend the Android build already supports it.

A browser-only/PWA signing route is not the first choice for recovery. Web Crypto keys can be non-extractable and stored by supported browser storage, but the API is limited to secure contexts and does not guarantee that the key is hardware-backed or protected by a fresh operating-system authentication for every signature. That is weaker and less predictable than a native Keystore/Secure Enclave key for the first recovery implementation.

## Implementation order

1. Keep the protocol core platform-neutral and finish its CI validation.
2. Add the installation-role model and migration tests. Do not alter the existing child setup flow for existing users.
3. Add the Parent Key mode screen with no child permissions or Home role.
4. Add Android Keystore P-256 generation and per-signature parent authentication; verify the actual authentication/hardware properties rather than assuming they exist.
5. Implement supervised QR pairing, key identity/confirmation, revocation and lost-phone recovery.
6. Implement durable child-side active-challenge and replay storage. Commit nonce/counter before any action.
7. Add the accessible camera scanner and response QR.
8. Connect only RESET_PARENT_PIN and RESTORE_NORMAL_USE. Keep Device Owner deprovisioning explicitly out of scope.
9. Red-team replay, cloned screenshots, wrong device/action, parent phone loss, app data clear, reinstall, reboot, system clock change, storage failure, screen-lock changes, and both physical devices.

**Release rule:** no Device Owner activation on an everyday family device until both the Parent Key and the independent lost-parent-phone recovery route have passed physical-device testing.


## Platform references

- Android Keystore non-exportable key material and authentication restrictions: https://developer.android.com/privacy-and-security/keystore
- Per-use key authentication and supported authenticator types: https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec.Builder#setUserAuthenticationParameters(int,int)
- AndroidX Biometric authenticator compatibility on API 28–29: https://developer.android.com/reference/androidx/biometric/BiometricPrompt.PromptInfo.Builder#setAllowedAuthenticators(int)
- Web Crypto secure-context and extractability limitations: https://developer.mozilla.org/en-US/docs/Web/API/CryptoKey/extractable and https://www.w3.org/TR/webcrypto-2/
- Apple Secure Enclave and CryptoKit, for a future separate iOS implementation: https://developer.apple.com/documentation/security/protecting-keys-with-the-secure-enclave and https://developer.apple.com/documentation/cryptokit
