# ADR 0009: Parent gate before the AI camera: BiometricPrompt, with an app PIN as fallback

Status: accepted (2026-11-16, human decision D7 in TT-005). Refined the same day:
- by O1 and O2;
- by **R2**, which corrects D7's "app PIN + BiometricPrompt" to mean two **alternative** methods, not two steps in sequence;
- by **R3**, the lockout;
- by **Q4**, biometric failure and cancel, and camera initialisation;
- by **Q5**, the exact lockout progression and reset.

## Context
The camera feature belongs to the parent. Young children may be near the phone, but should not open the camera feature on their own. Today the Android app opens the camera once the camera permission is granted, with no extra check (TT-004 audit §5).

## Decision

**Gate and methods (R2, Q4).** Before the Object Detection camera is initialised, the parent passes a **local parent gate** on the device. The gate has two **alternative** methods. They are not consecutive mandatory steps, and one successful method opens the gate.
- **Primary: Android `BiometricPrompt`.** Used when the device supports biometrics (checked through `BiometricManager`) and a biometric is enrolled.
- **Fallback: an app PIN of 4–6 digits (O2).** Used when biometrics are unavailable or cannot be used. If a biometric attempt **fails or is cancelled**, the parent may switch to the PIN immediately (Q4).

**Camera initialisation (Q4).** Camera initialisation is prohibited until the gate succeeds. The order is:
1. the gate succeeds;
2. the camera permission flow;
3. camera initialisation.

If the gate does not succeed, the camera stays inaccessible. The camera is released when the parent leaves the feature.

**One session (O2).** One successful unlock is valid for **one camera session** only; leaving the camera ends it.

**No biometric data.** The app never captures or stores biometric data. It only uses the result that the system `BiometricPrompt` returns. PIN material is stored securely on the device, never in plain text.

**PIN lockout (O2, R3, Q5).**
- Only **incorrect PIN submissions** count. A biometric failure or cancellation is not a wrong PIN attempt (Q4).
- After **5 consecutive incorrect PIN attempts** the PIN is locked. The lockout stages are:
  1. 30 seconds;
  2. 1 minute;
  3. 5 minutes;
  4. 15 minutes for every later lockout.

  A lockout never exceeds 15 minutes.
- After a lockout expires, the next lockout is triggered only after **5 more consecutive incorrect PIN attempts**, not after a single one.
- The wrong-attempt counter and the lockout stage reset **only** after:
  - a successful camera-gate authentication, or
  - a successful account re-login by the Parent.

  The expiry of a lockout does **not** reset the counter or the stage.

**Recovery (O1).** A forgotten or locked PIN is recovered by logging in again with the account password, and the parent then sets a new app PIN.

**Separate from account authentication (R2).** Account login (email and password, JWT and refresh tokens, ADR 0006) proves which account is used. The gate proves that the parent is holding the device now.
- The gate does not replace login, and login does not replace the gate.
- The gate does not change, refresh or store account tokens.
- An account re-login is used only for the reset and recovery rules above.

## Reason
- A quick local check fits a shared family phone better than repeating the account password.
- Making biometrics the primary method keeps the check fast where the device supports it.
- The platform biometric API keeps biometric data out of the app entirely.
- A PIN fallback makes the gate work on every supported device (minSdk 26), including devices without biometrics.
- A growing lockout, capped at 15 minutes, slows down guessing without locking a parent out for long.

## Consequences
- **Target state; implementation pending in a later task (TT-012).** Today there is no `androidx.biometric` dependency, no BiometricPrompt and no PIN. The camera prefers the front camera, while object detection needs the back camera.
- Adding the biometric library is a dependency download and needs approval in TT-012.
- No backend change is implied. If recovery or the PIN ever needs the server, that is a protected auth change under `HANDOFF_PROTOCOL.md` §7.
