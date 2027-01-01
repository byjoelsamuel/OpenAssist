"""OpenAssist — a fully offline, on-device voice assistant.

Design rules, enforced by code and tests:

1. No audio, transcript, or command ever leaves the device.
2. No cloud service is contacted. Network access is limited to hosts on the
   user's own LAN, declared in config, and enforced by `openassist.privacy`.
3. No telemetry, analytics, crash reporting, or usage counters exist.
4. No API keys are required to run. Local service tokens (Home Assistant, MPD)
   are read from the environment and never written to disk by OpenAssist.
"""

__version__ = "0.1.0"
__all__ = ["__version__"]
