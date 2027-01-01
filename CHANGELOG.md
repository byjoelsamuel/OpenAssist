# Changelog

## 0.1.1 — unreleased

### Fixed

- **The assistant opened but never listened.** Listening was gated on the show
  source being `SHOW_SOURCE_PUSH_TO_TALK`, which is how some phones report a
  side-button hold and not others. A Galaxy passes a different source and
  non-null arguments, so the gate never opened while the UI had already said
  "Listening". It sat silent, which is the worst failure available to something
  with no other way to report itself. A shown session now always listens.
- A watchdog reports when the recogniser produces nothing at all, instead of
  leaving the orb claiming to listen indefinitely.
- A missing microphone permission is now stated out loud. A session cannot
  request permissions itself, so it says to open the app.

### Added

- An introduction on first run, one sentence, once.
- "How does this work" explains the app at any time.
- Torch, media volume, and battery level.
- Opening apps by name, with fuzzy matching for what recognisers actually
  return. Abbreviations are not expanded: "youtube music" will not find "YT
  Music", and it refuses rather than opening something else.
- Alarms, handed to the phone's own clock app so they survive the assistant.
- Arithmetic and percentages.
- Coin flips, dice, and a number in a range.
- A "Try saying" section and how-to on the setup screen.

Skills that need the phone take a `DeviceActions` interface rather than calling
Android directly, so all of the above is tested on the JVM with a fake phone.

### Verified on hardware

Holding the side button opens OpenAssist and the orb draws over the home
screen. That was the one thing the platform reference would not confirm.

## 0.1.0 — superseded

First Android version. Replaces the Python command-line assistant entirely; that
code ran on a desktop and could never answer a phone's side button, which was the
point all along.

### Works

- Holds Android's digital assistant role, so holding the side button opens
  OpenAssist. `SHOW_SOURCE_PUSH_TO_TALK` distinguishes a physical button from
  the other ways the assistant can be summoned.
- A pastel orb drawn over whatever is on screen, which breathes with the
  microphone level while listening and pulses while thinking.
- Speech recognised on the device. The app uses the on-device recogniser and
  refuses to listen at all when it is unavailable, rather than falling back to
  one that may upload audio.
- Spoken replies through the system text-to-speech engine. The setup screen
  reports whether the chosen voice needs a network.
- Time, date, countdown timers, and a list of its own abilities.
- Deterministic intent matching with typed slots, and `explain()` to report
  which pattern matched and why.
- A setup screen showing the real state of the assistant role, the microphone
  permission, and on-device recognition.

### Privacy

- No internet permission. The build fails if manifest merging introduces it.
  That check has been confirmed to fail when the permission is present, not
  merely assumed to work.
- Nothing written to disk: no transcripts, no audio, no history.
- No analytics, identifiers or account.

### Known limits

- **Not run on a phone.** The build machine has no device, microphone or
  emulator. Everything described above compiles and passes its tests; the seam
  between this code and the real platform has not been exercised.
- Timers do not survive the session. `TimerReceiver` is a stub until 0.2.
- Smart home and music are designed but not implemented.
- Needs Android 12 or later, because on-device recognition does.
- A phone with no on-device language pack cannot use the app at all. This is a
  deliberate consequence of not falling back to a networked recogniser.

### Tests

37 JVM tests over intent matching, slot parsing and every built-in skill. Five
further tests render the orb through Robolectric and check its pixels; they need
a large Android runtime jar, so they run as `:app:orbPreview` after
`:app:stageRobolectricRuntime` and CI uploads the images.

The first version of that arrangement was wrong in a way worth recording: the
test task decided whether to include the orb tests by looking for the staged
jar, but Gradle evaluates those filters during configuration, before staging
runs. On a fresh clone the directory was always empty at that moment, so the
orb tests were excluded on every machine including CI, while the upload step
reported success with nothing to upload. A guard meant to skip them gracefully
had made them unreachable.

The matcher arrived with a bug the suite caught: a leading optional group
emitted its own trailing separator and the next word added a second, so
`"(hey) there"` could not match `"there"`. The same defect had been fixed once
before in the Python version and was reintroduced in the port.

### Licence

MIT.
