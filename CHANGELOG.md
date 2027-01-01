# Changelog

## v0.1.0 — first release

First working version. A voice assistant that runs entirely on your own device.

### Works

- **Intent engine.** Deterministic pattern matching with typed slots (`number`, `duration`, `onoff`, `percent`, `text`). Each type constrains the regex and validates the captured value, so a value that fails its parser means the pattern does not match at all.
- **Skill system.** Registry with entry-point discovery, so a pip-installed third-party skill needs no core changes. A skill that cannot reach its service registers anyway and reports what is missing.
- **Shipped skills.** Clock and date, timers, Home Assistant control, MPD music, self-description, and an easter egg.
- **Smart home.** Home Assistant client over the local network, matching spoken device names against the friendly names Home Assistant already knows.
- **Music.** MPD client for files on your own disk. Search, transport control, volume, now-playing.
- **Voice stack.** Adapters for openWakeWord, faster-whisper, Vosk, Piper and espeak, each imported lazily so the core installs without machine-learning dependencies.
- **CLI.** `ask`, `repl`, `listen`, `explain`, `skills`, `doctor`, `models`. Text mode runs with no models installed.
- **Egress guard.** `socket.connect` and `connect_ex` are patched to raise on any address outside loopback, private space and an explicit allowlist.

### Known limits

- Voice needs model files downloaded once before first use.
- A custom wake phrase needs a model trained for it; the shipped phrases are those openWakeWord provides.
- Local services must be given a literal IP address. Hostname support is a v0.2 item.
- No open-ended question answering. That is a deliberate trade for predictability, not a gap to be filled.
- Unlocking a lock asks for confirmation by repeating the request, because there is no follow-up turn mechanism yet.

### Tests

137 tests, passing with no models, no audio hardware and no network. Network clients are tested against local fake servers. Lint clean on Python 3.10 through 3.13.

### Licence

MIT. Speech models are downloaded separately and carry their own licences; check any voice you intend to ship.
