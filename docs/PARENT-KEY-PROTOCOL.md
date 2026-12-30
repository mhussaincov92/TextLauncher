# Little Guardian Parent Key protocol

## Purpose and current scope

Parent Key is the parent-phone role inside the same Little Guardian APK. The parent installation holds its own signing key; the child installation will store only the paired public key. The protocol must never put a parent PIN, private key, reusable password, or general unlock token in a QR code.

This document defines protocol version 1 and the current pure-Java wire-format core plus the first Android Keystore signing bridge. Pairing, durable child-side replay storage, camera scanning and recovery actions are not connected yet.

The protocol is deliberately limited to two actions:

- `RESET_PARENT_PIN`: authorises the parent to enter a new PIN directly on the child device. The QR carries no PIN.
- `RESTORE_NORMAL_USE`: authorises one attempt to reverse Little Guardian's own kiosk policies, stop its own services and offer Android Home settings.

Neither action removes Android Device Owner registration. That remains a separate Android management/deprovisioning issue and must not be represented as part of the app-level restore action.

## Challenge and approval exchange

1. The child device creates a fresh 128-bit installation ID (random and persisted locally), a 256-bit cryptographic nonce, and a monotonically increasing counter. It selects exactly one action.
2. It encodes a canonical version-1 challenge QR beginning `LGPKC1:`. The challenge is valid for **200 seconds**. This longer review window is intentional: a screen-reader user may need time to hear the device/action details, navigate the request, and complete authentication. Both issue and expiry values use the child device's monotonic `SystemClock.elapsedRealtime()` clock, not editable wall-clock time. The child remains authoritative for expiry. Clear any active challenge on boot and never resume a pre-reboot challenge.
3. The parent installation scans the challenge and displays the child installation identity and exact requested action in readable text and speech. It must not approve merely because a QR was recognised.
4. The parent authenticates locally, then signs the complete canonical challenge using its paired P-256 ECDSA private key. The private key is held in Android Keystore and requires fresh authentication for each approval.
5. The parent installation displays a one-use response QR beginning `LGPKA1:`.
6. The child scans it and verifies it against the exact challenge that the child itself saved as active. It checks the paired public key, exact payload bytes, device ID, action, counter, nonce, issue/expiry interval, protocol version and signature.
7. The child must durably consume the nonce and monotonically increasing counter before the protocol returns an authorisation. Only then may the caller execute the single named action.

The challenge embedded inside an approval is not trusted as a new request. A valid signature for an old, different or inactive challenge is rejected. The 200-second limit is still a strict deadline, not an inactivity timer that can be extended by wall-clock changes.

## Version-1 wire format

All integers are unsigned only where noted; multi-byte numeric fields are big-endian. Text is a fixed prefix followed by unpadded canonical Base64URL. The parser rejects padding, alternate Base64 spellings, extra bytes, unknown versions and unknown action IDs.

Challenge payload (79 bytes):

| Field | Size | Meaning |
|---|---:|---|
| Magic | 4 | ASCII `LGPC` |
| Version | 2 | Integer 1 |
| Installation ID | 16 | Random per-installation identifier |
| Nonce | 32 | Fresh cryptographic random value, not all zero |
| Counter | 8 | Positive, increasing per paired installation |
| Issued time | 8 | Child-device monotonic elapsed-realtime milliseconds |
| Expiry time | 8 | Exactly issued time + 200 seconds on the same monotonic clock |
| Action | 1 | 1 = reset parent PIN; 2 = restore normal use |

The approval envelope contains magic `LGPA`, version 1, the exact 79-byte challenge payload, and a length-prefixed ECDSA signature. The signature input is the fixed domain separator `LittleGuardian.ParentKey.Approval.v1|` followed by the exact challenge payload, using `SHA256withECDSA` on NIST P-256 (`secp256r1`).

QR is a transport, not a secret store. A screenshot is safe to copy as data, but an approval must only succeed once, for its intended device, active challenge and action, before its expiry.

## Replay and crash safety requirements

The child integration must store the active challenge before displaying it. It must synchronously and atomically commit the accepted nonce and latest counter before carrying out the requested action. The persistent replay store must:

- reject a previously consumed nonce;
- reject a counter that is not greater than the last accepted counter;
- bind the record to the current paired parent key and installation ID;
- survive process death and reboot;
- fail closed when storage cannot be read or committed;
- never clear replay state just because the app was reinstalled or an operation failed.

The Java core exposes a `ReplayGuard` interface and invokes it before returning an authorisation. The unit-test implementation is intentionally in-memory; it is not production persistence. Production must use transactional durable storage and handle concurrent scans/approval attempts so only one can win.

A successful authorisation is consumed even if the subsequent Android policy operation fails. A parent may create a fresh challenge and approve a retry. This prevents a copied response QR being replayed after a partial operation.

## Pairing is a separate security ceremony

A public key is not proof that the person presenting it is a parent. Do not silently trust a self-signed public key just because it arrived in a QR.

Initial pairing must be parent-supervised and performed in person. Pairing must require an independently verified parent action, create the parent's key inside Android Keystore, bind both sides to a fresh child-generated nonce and device installation ID, and make the adult compare the same short confirmation phrase on both devices before committing the key. The child must display the parent/device identity and require explicit confirmation. Replacing a paired key must never be an invisible overwrite.

The lost-parent-phone route is not yet implemented. It must be a physically separate recovery method, such as securely held one-use recovery codes, with a documented revocation/replacement ceremony. It must not be a cloud password reset or a hidden universal PIN. Until this exists, losing the only parent phone must not be mistaken for a solved recovery scenario.

## Android Keystore identity and authentication

- Generate one EC P-256 signing key under the Parent installation role only.
- The Android Keystore alias is fixed for this installation; an existing or invalidated key is never silently replaced.
- The private key is non-exportable. Only the public key/certificate may be exported later for supervised pairing.
- Every signature requires a fresh authentication event; there is no timed authentication grace period.
- A per-signature Android Keystore operation passed through a BiometricPrompt CryptoObject requires strong biometric authentication on all supported Android versions. Device-credential authentication uses a different time-windowed key authorisation model and is not used for this strict per-signature design.
- A biometric enrolment change invalidates the key. The parent must use the separately designed recovery/re-pairing process; automatic key replacement is forbidden.
- Report StrongBox, TEE, software-backed or unknown security level truthfully. Do not assume every device has StrongBox or even a hardware-backed Android Keystore.
- If no supported strong biometric is enrolled, key creation/signing fails closed and no response QR is produced. The independent offline recovery kit is the fallback; the app does not silently switch to a weaker key policy.

The authenticated signing bridge uses AndroidX BiometricPrompt with a prepared `Signature` CryptoObject. The caller must first display and announce the exact child identity and requested action, then invoke the prompt. A successful prompt produces only a response QR; it does not itself reset the PIN or change Android policy.

## Accessibility requirements

The parent flow must announce camera permission instructions, scanning state, code recognition, the device and exact action, and each confirmation control. Provide appropriate vibration and sound feedback when a code is recognised. The parent must be able to review the spoken and visible action details before signing. Camera failure, inability to aim, or a screen-reader limitation must not strand the parent: provide a separately designed manual one-use recovery method, not a reusable six-digit master code.

The child device's challenge display must have an accessible text representation and a clear spoken explanation. Neither device may require the user to distinguish QR colours or rely on silent timed messages. Test with TalkBack, SandFly, keyboard navigation, enlarged text and eSpeak-NG as the selected Android TTS engine.

## Implemented

- Canonical version-1 challenge and approval parsing/encoding.
- 200-second challenge, random nonce, device binding and typed action IDs.
- P-256 ECDSA/SHA-256 signing and verification with full-challenge signing.
- Rejection of malformed, non-canonical, wrong-version, wrong-action, wrong-device, altered-signature and expired responses.
- ReplayGuard callback occurs before an authorisation is returned and fails closed on runtime storage failure; current tests use an in-memory guard only.
- Parent-role-only Android Keystore P-256 key generation and loading.
- Per-use authenticated signing bridge using AndroidX BiometricPrompt CryptoObject.
- No silent replacement of existing/invalidated keys; key authentication configuration and security level can be inspected.
- JVM tests for exact 200-second expiry and the prepared-signature flow; Android instrumentation tests for role isolation and key policy construction.

## Not implemented yet

- Supervised child/parent pairing, second-parent pairing, parent-key revocation, lost-phone replacement and emergency recovery kit.
- Durable child-side installation ID, active challenge and replay-state storage.
- QR camera scanning, spoken scanner UI, haptics, manual recovery and user-facing confirmation screens.
- Connecting a verified approval to the parent's PIN reset or normal-use rollback logic.
- Host-driven process-death and physical-device acceptance on Android 9 and Android 16.

No Device Owner provisioning on an everyday family device until the entire independent recovery route, including lost-parent-phone handling, has been implemented and physically tested.
