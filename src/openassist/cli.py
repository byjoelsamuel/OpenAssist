"""Command line interface.

Subcommands:

    openassist ask "what time is it"     one request, then exit
    openassist repl                      type requests, no microphone needed
    openassist listen                    wake word and voice
    openassist explain "turn off light"  show which patterns match
    openassist skills                    list loaded skills and phrases
    openassist doctor                    diagnose an install
    openassist models download           fetch speech models
"""

from __future__ import annotations

import argparse
import logging
import sys
from pathlib import Path

from openassist import __version__
from openassist.config import Config, ConfigError, load_config

__all__ = ["main"]


def _build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="openassist",
        description="A voice assistant that runs entirely on your own device.",
    )
    parser.add_argument("--config", help="Path to config.yaml")
    parser.add_argument("--verbose", "-v", action="store_true", help="Log debug output")
    parser.add_argument("--version", action="version", version=f"openassist {__version__}")

    sub = parser.add_subparsers(dest="command", required=True)

    ask = sub.add_parser("ask", help="Handle one request and exit")
    ask.add_argument("text", nargs="+", help="What to ask")

    sub.add_parser("repl", help="Type requests interactively")

    sub.add_parser("listen", help="Listen for the wake word and respond by voice")

    explain = sub.add_parser("explain", help="Show which patterns match an utterance")
    explain.add_argument("text", nargs="+")

    sub.add_parser("skills", help="List loaded skills and the phrases they answer")

    sub.add_parser("doctor", help="Check that this install can actually run")

    models = sub.add_parser("models", help="Manage speech models")
    models.add_argument("action", choices=["download", "list"])
    models.add_argument("--engine", default="faster-whisper")

    return parser


def _load(args: argparse.Namespace) -> Config:
    try:
        return load_config(args.config)
    except ConfigError as exc:
        print(f"Configuration problem: {exc}", file=sys.stderr)
        raise SystemExit(2) from exc


def _cmd_ask(args: argparse.Namespace) -> int:
    from openassist.pipeline import Assistant

    assistant = Assistant(_load(args))
    try:
        response = assistant.handle_text(" ".join(args.text))
        print(response.display)
        return 0 if response.success else 1
    finally:
        assistant.shutdown()


def _cmd_repl(args: argparse.Namespace) -> int:
    from openassist.pipeline import Assistant

    assistant = Assistant(_load(args))
    print(f"OpenAssist {__version__}. Type a request, or 'quit' to leave.")
    print("Nothing you type leaves this machine.\n")

    try:
        while True:
            try:
                text = input("> ").strip()
            except (EOFError, KeyboardInterrupt):
                print()
                return 0
            if text.lower() in {"quit", "exit"}:
                return 0
            if not text:
                continue
            response = assistant.handle_text(text)
            print(f"  {response.display}\n")
    finally:
        assistant.shutdown()


def _cmd_listen(args: argparse.Namespace) -> int:
    from openassist.pipeline import Assistant

    config = _load(args)
    assistant = Assistant(config)

    messages = {
        "loading": "Loading {detail}...",
        "ready": "Listening for '{detail}'",
        "listening": "Yes?",
        "thinking": "...",
        "heard": "You said: {detail}",
        "answer": "  {detail}",
    }

    def on_event(state: str, detail: str) -> None:
        template = messages.get(state)
        if template:
            print(template.format(detail=detail))

    try:
        assistant.listen_forever(on_event=on_event)
        return 0
    except KeyboardInterrupt:
        print("\nStopped.")
        return 0
    except Exception as exc:  # noqa: BLE001 - surface a readable message
        print(f"Could not start listening: {exc}", file=sys.stderr)
        print("Run 'openassist doctor' to check your setup.", file=sys.stderr)
        return 1
    finally:
        assistant.shutdown()


def _cmd_explain(args: argparse.Namespace) -> int:
    from openassist.pipeline import Assistant

    assistant = Assistant(_load(args))
    try:
        text = " ".join(args.text)
        matches = assistant.explain(text)
        if not matches:
            print(f"Nothing matches {text!r}.")
            return 1
        for line in matches:
            print(line)
        return 0
    finally:
        assistant.shutdown()


def _cmd_skills(args: argparse.Namespace) -> int:
    from openassist.pipeline import Assistant

    assistant = Assistant(_load(args))
    try:
        for name, skill in sorted(assistant.registry.skills.items()):
            status = "" if getattr(skill, "available", True) else "  (not set up)"
            print(f"{name}{status}")
            for intent_name, templates in sorted(skill.intents().items()):
                print(f"  {intent_name}")
                for template in templates:
                    print(f"    {template}")
            print()
        return 0
    finally:
        assistant.shutdown()


def _cmd_doctor(args: argparse.Namespace) -> int:
    """Report what is present and what is missing, without guessing."""
    config = _load(args)
    ok = True

    print(f"OpenAssist {__version__}\n")

    source = config.source_path or "none found, using defaults"
    print(f"Config: {source}")

    print("\nOptional packages:")
    for package, extra in [
        ("sounddevice", "audio"),
        ("webrtcvad", "audio"),
        ("faster_whisper", "stt"),
        ("piper", "tts"),
        ("openwakeword", "wake"),
    ]:
        try:
            __import__(package)
            print(f"  {package}: installed")
        except ImportError:
            print(f"  {package}: missing — pip install 'openassist[{extra}]'")

    print("\nAudio devices:")
    try:
        import sounddevice as sd

        for index, device in enumerate(sd.query_devices()):
            if device.get("max_input_channels", 0) > 0:
                print(f"  input {index}: {device['name']}")
    except ImportError:
        print("  cannot list: sounddevice not installed")
    except Exception as exc:  # noqa: BLE001 - no audio subsystem at all
        print(f"  cannot list: {exc}")

    print("\nServices:")
    smarthome = config.skill_options("smarthome")
    if smarthome.get("host"):
        from openassist.integrations.homeassistant import (
            HomeAssistantClient,
            HomeAssistantError,
        )

        try:
            import os

            client = HomeAssistantClient(
                host=str(smarthome["host"]),
                token=str(smarthome.get("token") or os.environ.get("OPENASSIST_HA_TOKEN", "")),
                port=int(smarthome.get("port", 8123)),
            )
            print(f"  Home Assistant: {'reachable' if client.ping() else 'not answering'}")
        except HomeAssistantError as exc:
            print(f"  Home Assistant: {exc}")
            ok = False
    else:
        print("  Home Assistant: not configured")

    music = config.skill_options("music")
    from openassist.integrations.mpd import MpdClient, MpdError

    try:
        mpd = MpdClient(
            host=str(music.get("host", "127.0.0.1")), port=int(music.get("port", 6600))
        )
        print(f"  MPD: {'reachable' if mpd.ping() else 'not answering'}")
    except MpdError as exc:
        print(f"  MPD: {exc}")

    print("\nSkills:")
    from openassist.skills.loader import load_skills

    registry = load_skills(config)
    for name, skill in sorted(registry.skills.items()):
        if getattr(skill, "available", True):
            print(f"  {name}: ready")
        else:
            print(f"  {name}: {getattr(skill, 'unavailable_reason', 'not set up')}")

    return 0 if ok else 1


def _cmd_models(args: argparse.Namespace) -> int:
    """Download speech models.

    This is the only command that uses the network, and it is the only time
    OpenAssist ever does. It is kept separate and explicit for that reason.
    """
    if args.action == "list":
        config = _load(args)
        print(f"Config wake phrase:  {config.wake.phrase}")
        print(f"Config STT model:    {config.stt.model}  (in {config.stt.model_dir})")
        print(f"Config voice:        {config.tts.voice}  (in {config.tts.model_dir})")

        # Report what this machine actually has, rather than a hardcoded list
        # that drifts from the installed package.
        print("\nWake phrases installed:")
        try:
            from openassist.wake.openwakeword_engine import OpenWakeWordEngine

            phrases = OpenWakeWordEngine.available_phrases(
                config.wake.model_path or "models/wake"
            )
            for phrase in phrases:
                marker = "  <- configured" if phrase == config.wake.phrase else ""
                print(f"  {phrase}{marker}")
            if not phrases:
                print("  none found")
            elif config.wake.phrase not in phrases:
                print(
                    f"\n  Note: wake.phrase is '{config.wake.phrase}', which has no "
                    "model. Choose one above, or set wake.model_path."
                )
        except ImportError:
            print("  openwakeword is not installed")

        print("\nSpeech-to-text models found:")
        stt_dir = Path(config.stt.model_dir)
        found = sorted(p.name for p in stt_dir.iterdir()) if stt_dir.is_dir() else []
        for name in found:
            print(f"  {name}")
        if not found:
            print("  none — run 'openassist models download'")

        return 0

    print("Downloading models. This is the only network access OpenAssist performs.")
    print("Once finished, it never contacts the network again.\n")

    config = _load(args)
    failures = 0

    if args.engine in ("faster-whisper", "whisper"):
        try:
            from openassist.stt.base import create_stt

            create_stt(
                "faster-whisper",
                model=config.stt.model,
                model_dir=config.stt.model_dir,
                language=config.stt.language,
                compute_type=config.stt.compute_type,
                allow_download=True,
            )
            print(f"  speech to text: {config.stt.model} ready")
        except Exception as exc:  # noqa: BLE001 - report and continue
            print(f"  speech to text failed: {exc}")
            failures += 1

    if args.engine == "vosk":
        print(
            "  vosk models are not downloaded by this command. Fetch one from\n"
            "  https://alphacephei.com/vosk/models and unpack it into "
            f"{config.stt.model_dir}/"
        )

    # openWakeWord ships its wake word models inside the package, so there is
    # nothing to fetch. Earlier versions exposed a download helper; calling it
    # now raises AttributeError, so report what is actually present instead.
    try:
        from openassist.wake.openwakeword_engine import OpenWakeWordEngine

        phrases = OpenWakeWordEngine.available_phrases("models/wake")
        if phrases:
            print(f"  wake words available: {', '.join(phrases)}")
        else:
            print("  wake word: no models found")
            failures += 1
    except ImportError:
        print("  wake word: openwakeword not installed, skipped")
    except Exception as exc:  # noqa: BLE001
        print(f"  wake word check failed: {exc}")
        failures += 1

    print(
        "\nPiper voices are downloaded separately from "
        "https://github.com/rhasspy/piper/releases into " + config.tts.model_dir
    )

    return 1 if failures else 0


def main(argv: list[str] | None = None) -> int:
    parser = _build_parser()
    args = parser.parse_args(argv)

    logging.basicConfig(
        level=logging.DEBUG if args.verbose else logging.WARNING,
        format="%(levelname)s %(name)s: %(message)s",
    )

    handlers = {
        "ask": _cmd_ask,
        "repl": _cmd_repl,
        "listen": _cmd_listen,
        "explain": _cmd_explain,
        "skills": _cmd_skills,
        "doctor": _cmd_doctor,
        "models": _cmd_models,
    }
    return handlers[args.command](args)


if __name__ == "__main__":
    raise SystemExit(main())
