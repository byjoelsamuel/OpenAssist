# OpenAssist

A voice assistant that runs entirely on your own device. No cloud, no account, no API keys, no telemetry.

Ask it the time, set a timer, switch off the kitchen light, play an album. Everything — wake word, speech recognition, intent matching, speech synthesis — happens on your hardware. Unplug the network and it still works.

## Status

Alpha. The intent engine, skill system, timers, clock, Home Assistant control and MPD music control are implemented and tested. The voice stack (wake word, speech-to-text, text-to-speech) has working adapters but needs model files downloaded before first use. Text mode needs nothing at all.

Treat it as a starting point; `PLAN.md` lists what is still missing.

## Install

```bash
git clone https://github.com/byjoelsamuel/OpenAssist.git
cd OpenAssist
python3 -m venv .venv && source .venv/bin/activate
pip install -e .
```

That installs the core. Try it immediately, with no further setup:

```bash
openassist ask "what time is it"
openassist ask "set a timer for five minutes"
openassist repl
```

## Voice

Voice needs model files, which are a few hundred megabytes and downloaded once:

```bash
pip install -e ".[voice]"
openassist models download     # wake word, speech-to-text, voice
openassist listen              # say "hey jarvis", then your request
```

After that download nothing reaches the internet again. Home Assistant and MPD are still contacted over your own network, which is how they work.

| Stage | Engine | Runs on |
|---|---|---|
| Wake word | openWakeWord | CPU, ~1% of one core |
| Speech to text | faster-whisper (`base.en`) | CPU, ~1s per utterance |
| Text to speech | Piper | CPU, faster than real time |

A Raspberry Pi 4 or better handles all three. On a `tiny.en` model it works on a Pi 3.

openWakeWord ships models for `hey jarvis`, `hey mycroft`, `hey marvin` and `alexa`; `openassist models list` prints what your install has. A phrase outside that set needs a model trained for it, and OpenAssist refuses to start rather than quietly listening for words you did not choose.

## Configuration

```bash
cp config/config.example.yaml config/config.yaml
```

`config/config.yaml` is gitignored. Tokens are never written into it — a value like `${ENV:OPENASSIST_HA_TOKEN}` is read from your environment at startup.

### Smart home

Point it at a Home Assistant instance on your own network:

```yaml
skills:
  smarthome:
    host: 192.168.1.40
    token: ${ENV:OPENASSIST_HA_TOKEN}
```

`host` must be a literal IP address on your own network. A hostname such as `homeassistant.local` is rejected, because resolving it would itself be a lookup to the outside; use the IP your router shows. Public addresses are refused outright.

This stops a typo or a copied config from sending your token somewhere it should not go. It is not a lock: `privacy.allow_hosts` exists for unusual setups, and anything you put there is permitted. Do not put a public address in it.

### Music

Plays your own files through [MPD](https://www.musicpd.org/):

```yaml
skills:
  music:
    host: 127.0.0.1
    port: 6600
```

Streaming services are not supported, because every one of them requires a cloud account and sends your listening history somewhere. If you accept that trade-off, `mopidy-spotify` speaks the same MPD protocol and will work behind this skill.

## Writing a skill

A skill declares the phrases it answers and what to do when one matches:

```python
from openassist.skills.base import BaseSkill, Response, intent_handler

class CoffeeSkill(BaseSkill):
    name = "coffee"

    def intents(self):
        return {"coffee.brew": ["make (me) (a) coffee", "start the coffee"]}

    @intent_handler("coffee.brew")
    def _brew(self, intent, context):
        return Response(speech="Brewing.")
```

Drop it in `src/openassist/skills/builtin/`, or ship it as a separate package registering under the `openassist.skills` entry point. See `docs/WRITING_SKILLS.md`.

## What it understands

Intent matching is deterministic pattern matching, not a neural classifier. You can read every phrase the assistant knows, and `openassist explain "..."` shows you which pattern fired:

```bash
$ openassist explain "turn off the kitchen light"
smarthome.set_state  <-  turn {state:onoff} (the) {device:text}
```

This is a deliberate trade-off. It will not answer open-ended questions the way a large model would. In exchange it is predictable, auditable, testable, and runs on a Pi.

## Privacy

**No telemetry.** There is no analytics, crash reporting, or usage counter anywhere in the source. Grep for it.

**No audio retention.** Audio is held in a bounded in-memory ring buffer and overwritten as it goes. `audio/capture.py` has no disk path in it at all.

**No cloud credentials.** The only credentials are for services on your own network. Nothing here has an account to sign into.

**Egress guard.** `openassist/privacy.py` patches `socket.socket.connect` and raises on any address that is not loopback, private, or explicitly allowed. `tests/test_privacy.py` asserts it, and it blocks real requests.

What the guard covers:

- It covers TCP connections made through Python's `socket`, which is how every network call in this project is made.
- It does **not** cover DNS lookups, UDP, or a subprocess you add yourself. It is a backstop against a buggy or careless skill, not a sandbox against hostile code. If you install a third-party skill that wants to exfiltrate data, read it first.
- It is installed when the assistant starts. `openassist models download` runs deliberately outside it, because downloading models is the one task that needs the internet.

For a hard guarantee, run it on a machine with no route out. Nothing in the design depends on having one.

## Open source disclosure

OpenAssist is free software under the [MIT License](LICENSE). You may use, modify, distribute and sell it, including commercially, provided the copyright notice and licence text travel with it. It comes with no warranty.

It is an independent clean-room project. It is not affiliated with, endorsed by, or derived from Google, Apple, Amazon, or any assistant product of theirs. No proprietary code was decompiled, reverse-engineered, or copied. Where behaviour resembles a commercial assistant, that is convergence on the same obvious task, not shared implementation. "Google Assistant", "Siri" and "Alexa" are trademarks of their respective owners, used here only to describe what this project does differently.

It builds on open source work by others, each under its own licence:

| Component | Used for | Licence |
|---|---|---|
| [openWakeWord](https://github.com/dscripka/openWakeWord) | Wake word, optional | Apache-2.0 |
| [faster-whisper](https://github.com/SYSTRAN/faster-whisper) | Speech to text, optional | MIT |
| [Piper](https://github.com/rhasspy/piper) | Speech synthesis, optional | MIT |
| [Vosk](https://github.com/alphacep/vosk-api) | Speech to text, optional | Apache-2.0 |
| [webrtcvad](https://github.com/wiseman/py-webrtcvad) | Endpointing, optional | BSD-3-Clause |
| [PyYAML](https://github.com/yaml/pyyaml) | Config parsing, **required** | MIT |
| [sounddevice](https://github.com/spatialaudio/python-sounddevice) | Audio I/O, optional | MIT |

Speech models are downloaded separately and carry their own licences, which are not MIT. openWakeWord's bundled models and the Whisper weights are Apache-2.0 and MIT respectively; individual Piper voices vary, and some training corpora restrict commercial use. Check the licence of any voice you ship.

## Contributing

Issues and pull requests are welcome. Run `pytest` and `ruff check .` before opening one.

## Star history

[![Star History Chart](https://api.star-history.com/svg?repos=byjoelsamuel/OpenAssist&type=Date)](https://star-history.com/#byjoelsamuel/OpenAssist&Date)

## Licence

MIT — see [LICENSE](LICENSE).
