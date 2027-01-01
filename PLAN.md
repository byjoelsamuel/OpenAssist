# Plan

## Goal

A voice assistant that does the everyday jobs people actually use Google Assistant and Siri for, runs entirely on the user's own hardware, and is free for anyone to use, study, modify and ship.

## Why these choices

**Deterministic intent matching over a language model.** A small LLM that runs offline on a Pi is slow and unpredictable; a large one needs a datacentre. Pattern matching resolves a request in microseconds, gives identical output for identical input, and can be unit tested. Crucially it is *legible*: a user can read the list of phrases and know what their assistant understands. A neural classifier cannot offer that. The cost is no open-ended question answering, which is an acceptable trade for a device that controls your lights.

**Local service integration over cloud APIs.** Home Assistant and MPD both run on the user's network and expose local protocols. Building on those gets real smart home and music control without a single cloud account. Anything requiring a vendor OAuth flow is out of scope by design, not by omission.

**Standard library for network clients.** The Home Assistant and MPD clients use `urllib` and `socket` rather than `requests` or `python-mpd2`. Fewer dependencies means less third-party code handling an access token, and a smaller audit surface for a project whose main claim is privacy.

**Enforce privacy in code, not documentation.** A README promising "no cloud" is unverifiable. A `socket.connect` guard that raises on any non-local address, with a test asserting it, is a property of the build.

## Architecture

```
microphone
    │
    ▼
audio.capture ──► wake.detect ──► audio.vad ──► stt.transcribe
                  ("hey assistant")  (endpoint)      │
                                                     ▼
                                              nlu.RuleMatcher
                                                     │  Intent(name, slots)
                                                     ▼
                                              SkillRegistry
                                                     │
                                    ┌────────────────┼────────────────┐
                                    ▼                ▼                ▼
                              smarthome           music            timers
                              (Home Assistant)    (MPD)            (threads)
                                    └────────────────┼────────────────┘
                                                     │  Response(speech)
                                                     ▼
                                              tts.synthesise ──► speaker
```

Every arrow is a plain function call on plain data. No stage knows about the stage before it, so each is independently testable and replaceable.

## Layout

| Path | Holds |
|---|---|
| `src/openassist/privacy.py` | Egress guard |
| `src/openassist/config.py` | YAML config, env-var secret expansion |
| `src/openassist/nlu/` | Pattern compiler, slot parsers, matcher |
| `src/openassist/skills/` | Skill contract, registry, entry-point loader |
| `src/openassist/skills/builtin/` | Shipped skills |
| `src/openassist/integrations/` | Home Assistant and MPD clients |
| `src/openassist/stt/`, `tts/`, `wake/` | Engine adapters behind one interface each |
| `src/openassist/audio/` | Capture, voice activity detection, playback |
| `src/openassist/pipeline.py` | Wires the stages together |
| `src/openassist/cli.py` | `ask`, `repl`, `listen`, `explain`, `doctor`, `models` |

## Milestones

### v0.1 — Foundation *(this release)*
- [x] Egress guard with test coverage
- [x] Config loader with env-var secret expansion
- [x] Pattern compiler with typed slots (number, duration, on/off, percent, text)
- [x] Skill contract, registry, entry-point discovery
- [x] Clock and timer skills
- [x] Home Assistant client and smart home skill
- [x] MPD client and music skill
- [x] Engine adapters for openWakeWord, faster-whisper, Vosk, Piper
- [x] CLI with text mode that needs no models
- [x] `openassist doctor` to diagnose a broken install

### v0.2 — Voice in earnest
- [ ] Accept a hostname for local services by resolving it and verifying every
      resolved address is private, so `homeassistant.local` works without
      weakening the address check
- [ ] Barge-in: stop speaking when the user starts talking
- [ ] Follow-up turns without repeating the wake word
- [ ] Per-skill confirmation for irreversible actions (locks, garage doors)
- [ ] Custom wake word training from ~20 recorded samples
- [ ] Earcons so the user can hear state without watching a screen

### v0.3 — Reach
- [ ] Local calendar via CalDAV on the user's own server
- [ ] Reminders with persistence across restarts
- [ ] Shopping and task lists in local SQLite
- [ ] Multi-room: several satellites, one assistant
- [ ] Optional local LLM for open-ended questions, strictly outside the control path

### v0.4 — Accessibility and reach
- [ ] Languages beyond English (Whisper and Piper both support many)
- [ ] Screen reader friendly CLI output
- [ ] Prebuilt Raspberry Pi image so setup needs no terminal
- [ ] Web UI on localhost for users who do not use a terminal

## Explicitly out of scope

- Any cloud API, including "free tier" ones
- Any telemetry, including anonymised or opt-in
- Streaming services needing a vendor account
- Voice fingerprinting or speaker identification
- Wake word audio sent anywhere for "quality improvement"

## Testing

Everything deterministic is unit tested: slot parsing, pattern matching and specificity ranking, config loading and env expansion, skill routing, timer arithmetic, and the egress guard. Network clients are tested against fakes. Audio and model engines are smoke-tested only, since they need hardware and model files.

```bash
pytest                  # unit tests, no hardware or models needed
ruff check .
openassist doctor       # checks a real install
```
