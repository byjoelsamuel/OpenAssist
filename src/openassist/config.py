"""Configuration loading.

Config is a single YAML file. Secrets are never stored in it: a value written
as ``${ENV:VAR_NAME}`` is replaced at load time with that environment variable,
so tokens live in your shell or a gitignored .env and never in the repo.
"""

from __future__ import annotations

import os
import re
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

import yaml

__all__ = ["Config", "ConfigError", "expand_env", "load_config", "load_dotenv"]

_ENV_PATTERN = re.compile(r"\$\{ENV:([A-Za-z_][A-Za-z0-9_]*)\}")

def load_dotenv(path: str | Path = ".env") -> dict[str, str]:
    """Read a .env file into the environment, without overwriting what is set.

    Implemented here rather than with python-dotenv so the core package keeps
    a single dependency. Supports KEY=value, comments, blank lines and quoted
    values, which is all the documented .env.example uses.
    """
    file = Path(path)
    loaded: dict[str, str] = {}
    if not file.is_file():
        return loaded

    for line in file.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#") or "=" not in stripped:
            continue
        key, _, value = stripped.partition("=")
        key = key.strip()
        value = value.strip().strip("\"'")
        if key and key not in os.environ:
            os.environ[key] = value
            loaded[key] = value
    return loaded


DEFAULT_CONFIG_PATHS = (
    Path("config/config.yaml"),
    Path.home() / ".config" / "openassist" / "config.yaml",
    Path("/etc/openassist/config.yaml"),
)


class ConfigError(Exception):
    """Raised when configuration is missing or malformed."""


def expand_env(value: Any) -> Any:
    """Recursively replace ``${ENV:VAR}`` markers with environment values.

    A marker whose variable is unset becomes an empty string rather than an
    error, so an assistant with no Home Assistant token still starts — the
    smart-home skill simply reports itself unavailable.
    """
    if isinstance(value, str):
        return _ENV_PATTERN.sub(lambda m: os.environ.get(m.group(1), ""), value)
    if isinstance(value, dict):
        return {k: expand_env(v) for k, v in value.items()}
    if isinstance(value, list):
        return [expand_env(v) for v in value]
    return value


@dataclass
class AudioConfig:
    input_device: str | None = None
    output_device: str | None = None
    sample_rate: int = 16000
    frame_ms: int = 30
    vad_aggressiveness: int = 2
    silence_timeout_ms: int = 900
    max_utterance_ms: int = 15000


@dataclass
class WakeConfig:
    enabled: bool = True
    engine: str = "openwakeword"
    phrase: str = "hey assistant"
    model_path: str | None = None
    threshold: float = 0.5


@dataclass
class SttConfig:
    engine: str = "faster-whisper"
    model: str = "base.en"
    model_dir: str = "models/stt"
    language: str = "en"
    compute_type: str = "int8"


@dataclass
class TtsConfig:
    engine: str = "piper"
    voice: str = "en_US-amy-medium"
    model_dir: str = "models/tts"
    speed: float = 1.0


@dataclass
class PrivacyConfig:
    allow_hosts: list[str] = field(default_factory=list)
    allow_private_network: bool = True
    enforce_egress_guard: bool = True


@dataclass
class Config:
    audio: AudioConfig = field(default_factory=AudioConfig)
    wake: WakeConfig = field(default_factory=WakeConfig)
    stt: SttConfig = field(default_factory=SttConfig)
    tts: TtsConfig = field(default_factory=TtsConfig)
    privacy: PrivacyConfig = field(default_factory=PrivacyConfig)
    skills: dict[str, dict[str, Any]] = field(default_factory=dict)
    data_dir: str = "data"
    source_path: Path | None = None

    def skill_options(self, name: str) -> dict[str, Any]:
        """Options for one skill, or an empty dict. Skills must tolerate both."""
        return self.skills.get(name, {}) or {}

    def skill_enabled(self, name: str) -> bool:
        return bool(self.skill_options(name).get("enabled", True))


def _build_section(cls: type, data: dict[str, Any]) -> Any:
    """Instantiate a dataclass from `data`, ignoring unknown keys.

    Unknown keys are ignored rather than fatal so a config written for a newer
    version still boots on an older one.
    """
    valid = {f for f in cls.__dataclass_fields__}  # type: ignore[attr-defined]
    return cls(**{k: v for k, v in data.items() if k in valid})


def load_config(path: str | Path | None = None) -> Config:
    """Load config from `path`, or the first default location that exists.

    With no config file anywhere, defaults are returned. OpenAssist is usable
    out of the box in text mode with no configuration at all.
    """
    # A .env beside the project is loaded first, so ${ENV:...} can see it.
    load_dotenv()

    candidates = [Path(path)] if path else list(DEFAULT_CONFIG_PATHS)
    found = next((p for p in candidates if p.is_file()), None)

    if found is None:
        if path:
            raise ConfigError(f"No config file at {path}")
        return Config()

    try:
        raw = yaml.safe_load(found.read_text(encoding="utf-8")) or {}
    except yaml.YAMLError as exc:
        raise ConfigError(f"{found} is not valid YAML: {exc}") from exc

    if not isinstance(raw, dict):
        raise ConfigError(f"{found} must contain a YAML mapping at the top level")

    raw = expand_env(raw)

    return Config(
        audio=_build_section(AudioConfig, raw.get("audio", {}) or {}),
        wake=_build_section(WakeConfig, raw.get("wake", {}) or {}),
        stt=_build_section(SttConfig, raw.get("stt", {}) or {}),
        tts=_build_section(TtsConfig, raw.get("tts", {}) or {}),
        privacy=_build_section(PrivacyConfig, raw.get("privacy", {}) or {}),
        skills=raw.get("skills", {}) or {},
        data_dir=raw.get("data_dir", "data"),
        source_path=found,
    )
