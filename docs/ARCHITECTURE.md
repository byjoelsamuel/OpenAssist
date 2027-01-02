# Architecture

How the app is put together, for anyone reading the source or porting a piece
of it.

## The path a request takes

```
side-button hold
      ↓  Android's role system
OpenAssistVoiceService            registers the app as the device assistant
      ↓
OpenAssistSessionService          a separate process, :session
      ↓
OpenAssistSession                 the overlay: orb, transcript, answer
      ↓
Listener  ──────────────────────  on-device SpeechRecognizer
      ↓  text
Assistant
      ↓
SkillRegistry  ─────────────────  RuleMatcher, one per skill
      ↓  Intent(name, slots)
Skill.handle()  ────────────────  DeviceActions, for anything touching the phone
      ↓  Response(speech, display)
Speaker  ───────────────────────  TextToSpeech
```

## The layers, and why they are separate

**`nlu/`** turns a sentence into an `Intent`. `RuleMatcher` compiles patterns
such as `"set a timer for {duration:duration}"` into regexes with named groups;
`Slots` holds the typed slot patterns and their parsers (`number`, `duration`,
`onoff`, `percent`, `text`). No Android imports: it is a text-in, data-out
library and is tested as one.

Matching runs on normalised text, but captured values are read back from the
original words, aligned word by word. Lowercasing a place name is survivable;
lowercasing the body of a message someone is about to send is not.

**`skills/`** is where behaviour lives. A skill declares its patterns and
handles the intents they produce. `SkillRegistry` throws on registration if two
skills claim the same intent name, so a clash fails at startup rather than
silently picking a winner.

**`device/`** is the boundary. `DeviceActions` is an interface describing
everything the assistant can do to the phone — torch, volume, battery, apps,
alarms, dialling, messaging, media, navigation, search, camera, settings,
ringer. `AndroidDeviceActions` implements it against the real APIs.

This split is what makes the app testable. Skills import `DeviceActions`, never
Android, so the whole skill layer runs on the JVM against `FakeDevice` — a
fake phone that records what was asked of it. 86 tests, no emulator.

**`assistant/`** wires it together and owns the session lifecycle.

**`speech/`** wraps the two system services. `Listener` uses
`createOnDeviceSpeechRecognizer`, and if the phone has no on-device language
pack it refuses to listen rather than falling back to one that may upload.
`Speaker` queues an utterance until the engine has finished starting.

**`ui/`** is `OrbView`, which draws itself with `Canvas` — three drifting
radial gradients clipped to a circle, breathing with the microphone level. No
images, no animation library.

## Things worth copying

**Intents as data.** A skill returns `Response(speech, display, data)`, not a
string it has spoken. Whoever called it decides what to do with it, which is
why the same skills work in a unit test and on a phone.

**The device interface.** Putting every Android call behind one interface costs
an afternoon and buys a test suite that runs in twelve seconds.

**Failing loudly in the build.** A Gradle task fails the build if manifest
merging ever introduces the `INTERNET` permission, and the release workflow
checks the signed APK again afterwards. The promise is enforced rather than
documented.

**Refusing rather than degrading.** No on-device recogniser means no listening.
No contacts permission means a clear explanation, not a silent failure. An
assistant that quietly does the wrong thing is worse than one that says it
cannot.

## What it deliberately does not do

No `INTERNET`, no `CALL_PHONE`, no `SEND_SMS`, no `QUERY_ALL_PACKAGES`, no
crash reporting, no analytics. Calls and messages are prepared in the user's
own apps and left for them to send.

No local LLM. The matcher is deterministic: fast and predictable, and unable to
handle a phrasing nobody wrote a pattern for. That is the trade.

## Layout

```
app/src/main/java/dev/openassist/
  assistant/   Assistant, the VoiceInteractionService, session, AssistActivity
  device/      DeviceActions (interface), AndroidDeviceActions
  nlu/         RuleMatcher, Slots, Intent
  skills/      Skill, SkillRegistry, Response, builtin/
  speech/      Listener, Speaker
  ui/          OrbView, SetupActivity
app/src/test/  86 tests, JVM only
```
