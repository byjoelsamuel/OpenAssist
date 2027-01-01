# OpenAssist

A voice assistant that runs entirely on your own device. No cloud, no account, no API keys, no telemetry.

Ask it the time, set a timer, switch off the kitchen light, play an album. Everything — wake word, speech recognition, intent matching, speech synthesis — happens on your hardware. Unplug the network and it still works.

## Status

Alpha. The intent engine, skill system, timers, clock, Home Assistant control and MPD music control are implemented and tested. The voice stack (wake word, speech-to-text, text-to-speech) has working adapters but needs model files downloaded before first use. Text mode needs nothing at all.

Treat it as a foundation to build on rather than a finished product.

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
openassist listen              # say "hey assistant", then your request
```

After that download, nothing contacts the network again.

| Stage | Engine | Runs on |
|---|---|---|
| Wake word | openWakeWord | CPU, ~1% of one core |
| Speech to text | faster-whisper (`base.en`) | CPU, ~1s per utterance |
| Text to speech | Piper | CPU, faster than real time |

A Raspberry Pi 4 or better handles all three. On a `tiny.en` model it works on a Pi 3.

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

OpenAssist refuses any host that is not a private or loopback address, so it cannot be pointed at a vendor cloud by accident or by a bad config.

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

These are properties of the code, not promises:

- **No outbound connections.** `openassist/privacy.py` patches `socket.connect` and raises on any address outside loopback and your LAN. `tests/test_privacy.py` asserts this.
- **No telemetry.** There is no analytics, crash reporting, or usage counter anywhere in the source.
- **No audio retention.** Audio is held in a ring buffer and overwritten. Nothing is written to disk unless you turn on `debug.save_audio` yourself.
- **No cloud keys.** The only credentials are for services on your own network.

Verify it yourself: `pip install pip-audit && pip-audit`, then read `privacy.py`. It is under 60 lines.

## Open source disclosure

OpenAssist is free software under the [MIT License](LICENSE). You may use, modify, distribute and sell it, including commercially, provided the copyright notice and licence text travel with it. It comes with no warranty.

It is an independent clean-room project. It is not affiliated with, endorsed by, or derived from Google, Apple, Amazon, or any assistant product of theirs. No proprietary code was decompiled, reverse-engineered, or copied. Where behaviour resembles a commercial assistant, that is convergence on the same obvious task, not shared implementation. "Google Assistant", "Siri" and "Alexa" are trademarks of their respective owners, used here only to describe what this project does differently.

It builds on open source work by others, each under its own licence:

| Component | Licence |
|---|---|
| [openWakeWord](https://github.com/dscripka/openWakeWord) | Apache-2.0 |
| [faster-whisper](https://github.com/SYSTRAN/faster-whisper) | MIT |
| [Piper](https://github.com/rhasspy/piper) | MIT |
| [Vosk](https://github.com/alphacep/vosk-api) | Apache-2.0 |
| [python-mpd2](https://github.com/Mic92/python-mpd2) | LGPL-3.0 |
| [webrtcvad](https://github.com/wiseman/py-webrtcvad) | BSD-3-Clause |

Speech models carry their own licences, listed in `docs/MODELS.md` after download.

## Contributing

Issues and pull requests are welcome. Run `pytest` and `ruff check .` before opening one.

## Star history

[![Star History Chart](https://api.star-history.com/svg?repos=byjoelsamuel/OpenAssist&type=Date)](https://star-history.com/#byjoelsamuel/OpenAssist&Date)

## Licence

MIT — see [LICENSE](LICENSE).
