## What does this change?

<!-- One or two sentences. Link the issue it closes: "Closes #123". -->

## Why?

<!-- The problem being solved, not the diff. -->

## How was it verified?

<!--
Which platforms did you actually run this on? For scanner changes, say which
device and which barcode formats you tested against — "it compiles" is not
verification for a camera library.
-->

- [ ] Android (device/emulator + OS version: )
- [ ] iOS (device/simulator + OS version: )

---

## Checklist

- [ ] Updated `README.md` and `scanner/README.md` for any new public type, composable, or supported format
- [ ] Added/updated tests in `scanner/src/commonTest/` or `scanner-generator/src/commonTest/` (or `androidDeviceTest/` where a device is required)
- [ ] No new public API without KDoc — every `public`/`internal expect` declaration documents `@param`, `@property`, `@return` as applicable
- [ ] Platform-specific dependencies stay in `androidMain`/`iosMain`, never `commonMain`
- [ ] Platform quirks and workarounds are explained in a comment where a future contributor will find them
- [ ] `scripts/check.sh full` passes locally (and `scripts/check.sh ios` on a Mac for a change to `scanner/src` or `scanner-generator/src`)
- [ ] Uses no Android API below **minSdk 24**

## Breaking changes

<!--
Anything that changes or removes a public signature in
com.mena97villalobos.scanner. Write "None" if there are none — this drives the
version bump on the next release.
-->

None
