"""Skill discovery.

Built-in skills and third-party packages load through the same mechanism: an
entry point in the ``openassist.skills`` group. A skill package installed with
pip is therefore a first-class citizen with no core changes.
"""

from __future__ import annotations

import logging
from importlib.metadata import entry_points

from openassist.config import Config
from openassist.skills.base import SkillRegistry

__all__ = ["load_skills"]

log = logging.getLogger(__name__)


def load_skills(config: Config, include_entry_points: bool = True) -> SkillRegistry:
    """Build a registry from built-ins plus any installed skill packages.

    A third-party skill that raises on import is logged and skipped rather than
    taking the whole assistant down with it.
    """
    registry = SkillRegistry()

    # Built-ins are imported directly so a broken install still has a core.
    from openassist.skills.builtin import register_all

    register_all(registry, config)

    if not include_entry_points:
        return registry

    try:
        discovered = entry_points(group="openassist.skills")
    except TypeError:  # pragma: no cover - Python <3.10 signature
        discovered = entry_points().get("openassist.skills", [])  # type: ignore[attr-defined]

    for entry in discovered:
        if entry.name == "builtin":
            continue  # Already registered above.
        try:
            register = entry.load()
            register(registry, config)
            log.info("Loaded skill package: %s", entry.name)
        except Exception:  # noqa: BLE001 - one bad skill must not stop startup
            log.exception("Skill package '%s' failed to load and was skipped", entry.name)

    return registry
