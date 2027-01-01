"""Skills shipped with OpenAssist.

`register_all` is the entry point named in pyproject.toml. Skills that need
configuration receive their own options block; skills that do not, take none.
A skill that cannot reach its service registers anyway and reports itself
unavailable, so `what can you do` stays honest about what is set up.
"""

from __future__ import annotations

from typing import TYPE_CHECKING

from openassist.skills.builtin.easter_eggs import EasterEggSkill
from openassist.skills.builtin.help import HelpSkill
from openassist.skills.builtin.music import MusicSkill
from openassist.skills.builtin.smarthome import SmartHomeSkill
from openassist.skills.builtin.time_date import TimeDateSkill
from openassist.skills.builtin.timers import TimerSkill

if TYPE_CHECKING:
    from openassist.config import Config
    from openassist.skills.base import SkillRegistry

__all__ = [
    "EasterEggSkill",
    "HelpSkill",
    "MusicSkill",
    "SmartHomeSkill",
    "TimeDateSkill",
    "TimerSkill",
    "register_all",
]


def register_all(registry: SkillRegistry, config: Config) -> None:
    """Register every built-in skill the user has not disabled."""
    if config.skill_enabled("time_date"):
        registry.register(TimeDateSkill())

    if config.skill_enabled("timers"):
        registry.register(TimerSkill())

    if config.skill_enabled("smarthome"):
        registry.register(SmartHomeSkill(config.skill_options("smarthome")))

    if config.skill_enabled("music"):
        registry.register(MusicSkill(config.skill_options("music")))

    if config.skill_enabled("easter_eggs"):
        registry.register(EasterEggSkill())

    if config.skill_enabled("help"):
        registry.register(HelpSkill(registry))
