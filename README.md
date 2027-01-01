# OpenAssist

An assistant for Android that answers when you hold the side button. It runs on
the phone: no account, no server, and nothing recorded or uploaded.

Hold the side button and a pastel orb appears over whatever you were doing.
Speak, and it answers.

> **v0.1.0 — early.** Smart home and music are designed but not built; see
> [Roadmap](#roadmap). It has been run on a phone: the orb appears over the
> home screen when the side button is held. See
> [What has and has not been tested](#what-has-and-has-not-been-tested).

## Why

Holding the side button on most Android phones opens an assistant that needs an
account, sends what you say to a server, and often misunderstands the request
anyway. OpenAssist takes that button and answers locally.

## Install

Download `openassist-android.apk` from
[Releases](https://github.com/byjoelsamuel/OpenAssist/releases/latest) and open
it. You will need to allow installing from unknown sources.

> Upgrading from a build installed before v0.1.2? Uninstall it first. Those
> were debug-signed, and Android refuses to replace an app with one signed by a
> different key.

To build it yourself:

```bash
git clone https://github.com/byjoelsamuel/OpenAssist.git
cd OpenAssist
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Releases are built by pushing a `v*` tag; see
[docs/PLAY_LISTING.md](docs/PLAY_LISTING.md) for signing and the store
checklist.

Then open OpenAssist and work through the three items on the setup screen. It
shows the real state of each and will not pretend to be ready when it is not.

| Step | Why |
|---|---|
| Make OpenAssist your assistant | So the side button reaches it. Android calls this the digital assistant role. |
| Allow the microphone | It cannot hear you otherwise. |
| On-device recognition | Without it, speech would go to a server, which OpenAssist will not do. |

**Android 12 (API 31) or later.** On-device speech recognition arrived in that
version, and there is no offline recognition to build on without it.

## What it understands

| Say | It does |
|---|---|
| "What time is it" | Time and date |
| "Set a timer for five minutes" | Countdown; also "how long is left", "cancel the timer" |
| "Set an alarm for 7 30" | Hands it to your clock app, so it survives |
| "Call Mum" | Opens the dialer, filled in |
| "Text Sarah saying running late" | Opens your messaging app, filled in |
| "Pause" / "next song" | Controls whatever is playing |
| "Open WhatsApp" | Opens an app by name |
| "Navigate to Euston" | Directions in your maps app |
| "Turn on the torch" | Torch |
| "Set the volume to 70 percent" | Volume; also "louder", "quieter" |
| "Silence my phone" | Silent, vibrate, ring |
| "Take a photo" | Opens the camera |
| "Open wifi settings" | Settings panels |
| "What's the battery" | Charge and charging state |
| "What's 15 percent of 80" | Arithmetic |
| "Flip a coin" | Dice, random numbers |
| "Search for tide times" | Hands it to your browser, and says so |
| "How does this work" | Explains itself |
| "What can you do" | Lists all of the above |

**Calls and messages are prepared, never sent.** OpenAssist opens your dialer
or messaging app with everything filled in and leaves the last tap to you. A
misheard name should not be able to ring someone.

The first time you open it, it introduces itself in one sentence and gets out
of the way.

Phrasings are patterns, not a fixed script: "set a timer for five minutes",
"timer for 5 minutes" and "set a 5 minute timer" all work, and so do
contractions like "what's the time".

## Privacy

This is the point of the project, so it is worth being exact about what is and
is not true.

**What is true:**

- The app has no internet permission. It is not declared in the manifest, so the
  operating system refuses network access to the app's own code. This is
  enforced by Android, not by a promise in this README.
- Speech is recognised by `createOnDeviceSpeechRecognizer`, which runs locally.
- Nothing is written to disk: no transcripts, no audio, no history.
- No analytics, no crash reporting, no identifiers, no account.

Full policy: [PRIVACY.md](PRIVACY.md).

**What to know:**

- Android's speech recogniser is a separate app, usually Google's. It runs in
  its own process under its own permissions. OpenAssist asks it for the
  on-device recogniser specifically, and declines to listen at all when that is
  unavailable rather than falling back to one that may upload. What that
  separate app does internally is outside any guarantee this project can make.
- Text-to-speech is likewise a system engine. The setup screen reports whether
  the selected voice needs a network.
- Asking it to search the web, or for directions, hands your query to your
  browser or maps app. That app then does what it does, under its own privacy
  policy. OpenAssist says out loud when this happens, and still holds no
  network permission of its own.
- Contacts are read only at the moment you ask to call or message someone by
  name, and only if you allow it. Decline, and everything else still works.

## How it works

```
 side button held
        │
        ▼
 VoiceInteractionService ──── the system binds this while OpenAssist
        │                     is the assistant; it holds no microphone
        ▼
 VoiceInteractionSession ──── its own process, draws the orb over
        │                     whatever is on screen
        ├── SpeechRecognizer (on-device) ──► transcript
        ├── RuleMatcher ──► intent + typed slots
        ├── SkillRegistry ──► a skill handles it
        └── TextToSpeech ──► spoken reply
```

Intent matching is deterministic: patterns with typed slots, compiled to
regexes. A neural classifier would cover more phrasings, but it cannot be read,
diffed, or explained to someone whose timer did not go off. Every pattern this
app will match is in the source, and `Assistant.explain()` reports which one won
and why.

Slot types do double duty. `{duration:duration}` both constrains what can be
captured and validates it, so "set a timer for the oven" fails to match instead
of reaching the timer handler with nonsense in it.

## Writing a skill

A skill is plain Kotlin with no Android in it, which is why skills are testable
without a device.

```kotlin
class CoffeeSkill : Skill {
    override val name = "coffee"
    override val summary = "Starts a brew"

    override val patterns = mapOf(
        "coffee.brew" to listOf(
            "make (me) (a) coffee",
            "brew {cups:number} cups",
        ),
    )

    override fun handle(intent: Intent): Response {
        val cups = intent.int("cups") ?: 1
        return Response.ok("Brewing $cups.")
    }
}
```

Register it in `Assistant`. Pattern syntax:

| Syntax | Meaning |
|---|---|
| `word` | Must appear |
| `(word)` | Optional |
| `(a\|an)` | Optional, any of these |
| `{name:type}` | Captures a typed value |

Slot types: `number`, `duration`, `onoff`, `percent`, `text`.

## What has and has not been tested

Being straight about this matters more than looking finished.

**Verified on a phone:** holding the side button opens OpenAssist, and the
orb draws over the home screen. That was the one thing the platform
documentation would not confirm, and it works.

**Verified by tests:** 63 tests pass on the JVM, covering intent matching, slot
parsing and every skill. The app compiles to an installable APK, the assistant
declaration is confirmed present in the built manifest, and the absence of the
internet permission is checked by the build itself — `assemble` fails if
anything adds it, and that check has been confirmed to fail when the permission
is present rather than merely assumed to work.

**Rendered in CI, not here:** five tests draw the real orb through Robolectric
and check its pixels. They need a ~100 MB Android runtime jar that the build
machine could not fetch past Maven Central's rate limiting, so they live in a
separate task:

```bash
./gradlew :app:stageRobolectricRuntime   # fetches the runtime
./gradlew :app:orbPreview                # renders, writes build/orb-preview/
```

Two invocations on purpose: Gradle resolves a test task's filters during
configuration, so one command would configure the orb task before the runtime
was staged. CI runs both and uploads the images, which is where to look at the
orb without a phone.

**Not verified:** no recognised speech has yet produced a spoken reply on a
real phone. The first build on hardware opened and showed the orb but never
started listening, because listening was gated on the show source being a
physical button — which is how some phones report it and not others. That is
fixed, and a watchdog now reports when the recogniser says nothing at all,
rather than leaving the orb claiming to listen. Whether recognition and the
spoken reply work on a given phone is still open.

Known limits worth naming:

- App matching does not expand abbreviations, so "youtube music" will not find
  "YT Music". It refuses rather than opening something else.
- Timers do not survive the session.
- A phone with no on-device language pack cannot use the app at all.

If you run it, what happens is genuinely useful information — please open an
issue either way.

## Roadmap

| Version | What |
|---|---|
| 0.1 | Assistant role, orb, on-device speech, time and timers |
| 0.2 | Timers that survive the session, via AlarmManager |
| 0.3 | Smart home over a local hub |
| 0.4 | Music control on the device |

Deliberately out of scope: cloud fallback, accounts, telemetry, a wake word
(holding the button is the point), and anything that would make the app want the
internet permission it does not have.

## Open source disclosure

MIT licensed. Use it, change it, sell it, fork it; keep the copyright notice
and the licence text, and understand that it comes with no warranty. Full terms
in [LICENSE](LICENSE).

OpenAssist is not affiliated with, endorsed by, or derived from Google, Apple,
Samsung or Amazon. It is not a reverse-engineered copy of any of their
assistants. Google Assistant, Gemini, Siri, Bixby and Alexa run their
understanding on servers that are not public, so there is nothing in them to
copy. This app is an independent implementation built against Android's public
assistant APIs, which any app may use. Those names appear here only to describe
what this is an alternative to, and remain the trademarks of their owners.

Third-party components, all under permissive licences:

| Component | Licence | Role |
|---|---|---|
| AndroidX / Material Components | Apache 2.0 | UI |
| Kotlin standard library | Apache 2.0 | Language runtime |
| JUnit | EPL 1.0 | Tests only |
| Robolectric | Apache 2.0 | Tests only |

Speech recognition and speech synthesis come from the operating system and are
not bundled.

## Contributing

Issues and pull requests are welcome, particularly from anyone who can run this
on real hardware. A new skill needs tests; there is no device in CI, so a skill
that cannot be tested on the JVM has its Android parts in the wrong place.

## Star history

[![Star History Chart](https://api.star-history.com/svg?repos=byjoelsamuel/OpenAssist&type=Date)](https://star-history.com/#byjoelsamuel/OpenAssist&Date)

## Licence

[MIT](LICENSE)
