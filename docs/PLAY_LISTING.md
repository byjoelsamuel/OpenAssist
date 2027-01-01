# Play Console notes

What the store listing needs, and the answers that match what the app actually
does. Written so the Data safety form can be filled in without guessing.

## Data safety form

**Does your app collect or share any of the required user data types?** No.

That answer is unusual enough that it gets checked, so the reasoning is worth
having to hand: the app holds no `INTERNET` permission, so it cannot transmit
anything. A reviewer can confirm that from the APK itself.

| Question | Answer |
|---|---|
| Data collected | None |
| Data shared | None |
| Data encrypted in transit | Not applicable, nothing is transmitted |
| Users can request deletion | Not applicable, nothing is stored off-device |

## Sensitive permissions

**Microphone.** Declared use: voice input for the assistant. Audio goes to the
system on-device recogniser and is discarded. Not recorded, not stored, not
transmitted.

**Contacts.** Optional, requested in context, used only to turn a spoken name
into a phone number at the moment the user asks to call or message someone.
Not read otherwise, not copied, not transmitted.

The app does **not** request `CALL_PHONE`, `SEND_SMS`, `READ_SMS`,
`READ_CALL_LOG` or `QUERY_ALL_PACKAGES`, all of which carry extra declaration
requirements. Calls and messages are prepared in the user's own apps, leaving
the final tap to them.

**Package visibility.** A `<queries>` element limited to apps with a launcher
icon, plus named intents for the dialer, messaging, maps, browser, camera and
clock. Not `QUERY_ALL_PACKAGES`.

## Default assistant role

The app registers a `VoiceInteractionService` so it can be chosen as the
device's digital assistant. The user selects this through Android's own role
request; the app cannot grant it to itself. The setup screen explains what the
role does before asking.

## Privacy policy

Required, because the app requests microphone and contacts access. Host
`PRIVACY.md` and give Play the URL. GitHub Pages serves it from the repository
with no extra work.

## Before the first upload

- Build with `./gradlew :app:assembleRelease`, or push a `v*` tag and let the
  Release workflow do it.
- Confirm the upload is signed with your own key and **not** a debug key. A
  debug-signed build cannot be published, and anyone who installed one cannot
  upgrade to a properly signed build afterwards.
- Back up the keystore and its passwords. Losing them means never being able to
  update the app again.
- Consider Play App Signing, which keeps a recoverable copy of the signing key.

## Release checklist

1. `./gradlew clean :app:testDebugUnitTest` passes.
2. Write `.github/releases/vX.Y.Z.md`. The workflow refuses to publish without it.
3. Push the tag: `git tag vX.Y.Z && git push origin vX.Y.Z`.
4. The workflow builds, signs, verifies the signature, re-checks that the
   signed APK has no `INTERNET` permission, and publishes the release.
5. Download `openassist-android.apk` from the release and upload it to Play.
