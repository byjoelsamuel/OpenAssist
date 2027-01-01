"""Natural language understanding.

OpenAssist resolves speech to intents with deterministic pattern matching
rather than a language model. That choice is deliberate:

* It runs in microseconds on a Raspberry Pi.
* Identical input always produces identical output, so it can be unit tested.
* A user can read `patterns.py` and know exactly what their assistant
  understands, which is not true of a neural intent classifier.

An optional local language model can be added later for open-ended questions.
It is not required, and nothing in the control path depends on it.
"""

from openassist.nlu.base import Intent, IntentMatch, NoMatch
from openassist.nlu.rules import RuleMatcher

__all__ = ["Intent", "IntentMatch", "NoMatch", "RuleMatcher"]
