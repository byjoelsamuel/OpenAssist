# Plan

## Goal

An Android assistant that answers the side-button hold and runs entirely on the
phone. It should be genuinely useful for the handful of things people actually
ask an assistant, and honest about everything else.

## Why these choices

**Native Kotlin, not a cross-platform framework.** The assistant role is a
platform API. A framework would need a native bridge for the one thing the app
exists to do, and iOS cannot take the side button at all, so there is nothing to
share.

**No internet permission.** The privacy claim is worth more when the operating
system enforces it. The build fails if a dependency adds the permission through
manifest merging, which is how such a claim normally erodes.

**The on-device recogniser, and no fallback.** Android's default recogniser may
send audio to a server; the platform documentation says so. `EXTRA_PREFER_OFFLINE`
is a request, not a guarantee. `createOnDeviceSpeechRecognizer` is local by
definition, and the app refuses to listen rather than use anything else. This
costs compatibility on phones without an on-device language pack, and the setup
screen says so plainly instead of failing quietly.

**Deterministic intent matching.** Patterns with typed slots, compiled to
regexes. A small classifier would handle more phrasings, but when an assistant
misunderstands, the useful question is "why", and a weights file cannot answer
it. `Assistant.explain()` can.

**Canvas for the orb, not Compose.** The orb lives in a window owned by a
service. Compose there needs lifecycle and saved-state owners attached to the
decor view by hand, which is a failure mode for a few gradients.

**The session service in its own process.** The platform documentation is
explicit that UI belongs in the session service and that it should run apart
from the interaction service, which stays bound for as long as the app is the
assistant.

## Architecture

```
 side button held
        │
        ▼
 OpenAssistVoiceService        always bound while OpenAssist is the
 (VoiceInteractionService)     assistant; holds no microphone
        │
        │ system starts a session
        ▼
 OpenAssistSessionService      separate process (:session)
        │
        ▼
 OpenAssistSession             onCreateContentView returns the window
 (VoiceInteractionSession)     the system shows over everything
        │
        ├─ Listener ─────► on-device SpeechRecognizer ─► transcript
        ├─ Assistant ────► RuleMatcher ─► Intent + slots
        │                      └─► SkillRegistry ─► Skill ─► Response
        ├─ Speaker ──────► TextToSpeech
        └─ OrbView ──────► the pastel orb, driven by mic level
```

## Layout

| Path | What |
|---|---|
| `nlu/` | Pattern compiling, slot parsing. No Android. |
| `skills/` | Skill contract, registry, built-ins. No Android. |
| `assistant/` | The voice services and the session. |
| `speech/` | Recogniser and synthesiser adapters. |
| `ui/` | The orb. |
| `SetupActivity` | Role, permission and offline-recognition status. |

`nlu/` and `skills/` carry no Android imports on purpose: that is what makes the
decision path testable without a device, which is the only part that can be
tested on a build machine.

## Milestones

**0.1 — the button works.** Assistant role, orb, on-device recognition, time and
timers. Timers live only as long as the session.

**0.2 — timers that survive.** AlarmManager, a notification when one fires, and
timers that outlive the session. `TimerReceiver` is a stub until then.

**0.3 — smart home.** A local hub over the LAN. This is the first feature that
needs a network connection of any kind, so it needs a deliberate decision about
the internet permission: most likely a separate build flavour, so the base app
keeps its guarantee.

**0.4 — music.** Control whatever is already playing on the device through the
media session APIs, which needs no network.

## Explicitly out of scope

- Cloud fallback of any kind.
- Accounts, telemetry, crash reporting.
- A wake word. Holding the button is the premise; always-on listening is the
  thing people are trying to get away from.
- iOS. Apple does not let an app replace Siri or take the side button, so the
  central feature cannot exist there.

## Testing

Everything in `nlu/` and `skills/` is tested on the JVM and runs in CI.
`OrbView` is rendered through Robolectric and its pixels inspected, because a
view whose entire job is to be looked at is not tested by checking its state
machine.

What no test here can cover: a real button-hold, a real microphone, the system
recogniser, and whether the session window appears above a full-screen app on
every manufacturer's build. That gap is recorded in the README rather than
papered over, and closing it needs someone with a phone.
