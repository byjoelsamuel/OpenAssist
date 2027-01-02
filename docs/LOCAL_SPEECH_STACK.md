# Local speech stack

Notes for anyone building a local voice assistant. Written because OpenAssist
is often assumed to bundle an open-source speech model, and it does not.

Every licence below was read from the project's own LICENSE file or its PyPI
metadata on 2 January 2027, not recalled. Check again before you ship: Piper
has already changed licence once, as described below.

## What OpenAssist actually uses

**No open-source speech model at all.** The Android app calls the operating
system:

| Job | What it calls | Whose code |
|---|---|---|
| Speech to text | `SpeechRecognizer.createOnDeviceSpeechRecognizer()` | The phone's recogniser, usually Google's. Proprietary. |
| Text to speech | `android.speech.tts.TextToSpeech` | The phone's TTS engine. Usually proprietary. |
| Wake | None. The OS delivers the side-button hold | Android's `VoiceInteractionService` |
| Understanding the request | Regex patterns with typed slots, in this repo | Ours, Apache-2.0 |

Two consequences worth being clear about:

Recognition runs on the phone, which is why the app can hold no network
permission. But "on device" is not the same as "open source": the model is the
manufacturer's, and you cannot read it, retrain it, or move it to a desktop.

That trade was deliberate for a phone app. The system recogniser is already
installed, costs no download, is hardware-accelerated, and handles dozens of
languages. Bundling Whisper would have meant shipping 75 MB or more and writing
the audio pipeline by hand. For a local AI on a computer, the trade goes the
other way — see below.

## What the earlier Python prototype used

Before this became an Android app it was a Python assistant on a desktop. That
version is gone from `main` but is in the history, and it used a real
open-source stack. This is the part to copy.

| Job | Project | Licence (verified) | Notes |
|---|---|---|---|
| Speech to text | [faster-whisper](https://github.com/SYSTRAN/faster-whisper) | **MIT** | CTranslate2 reimplementation of Whisper. Around 4× faster than the reference and lighter on memory. Tested and working. |
| Speech to text, lightweight | [Vosk](https://github.com/alphacep/vosk-api) | **Apache-2.0** | Streams, runs on a Raspberry Pi, models from 50 MB. Less accurate than Whisper. Use it when latency or RAM matters more than accuracy. |
| Whisper models | [openai/whisper](https://github.com/openai/whisper) | **MIT** | Weights included. `base.en` is a sensible start; `small.en` if there is GPU to spare. |
| Text to speech | [Piper](https://github.com/OHF-voice/piper1-gpl) | **GPL-3.0-or-later** | Read the warning below before using it. |
| Wake word | [openWakeWord](https://github.com/dscripka/openWakeWord) | **Apache-2.0** | Pretrained models for "hey jarvis", "alexa", "hey mycroft", "hey rhasspy". Tested and working. |
| Voice activity detection | [webrtcvad](https://pypi.org/project/webrtcvad/) | **MIT** | Chromium's VAD. Tells you when speech stops so you can close the recording. |
| Voice activity detection, better | [Silero VAD](https://github.com/snakers4/silero-vad) | **MIT** | Neural, noticeably better in noise, still tiny. |
| Audio in and out | [sounddevice](https://pypi.org/project/sounddevice/) | MIT per its docs; PyPI metadata carries no licence field | PortAudio bindings. Verify before relying on it. |

An alternative to faster-whisper worth knowing:
[whisper.cpp](https://github.com/ggml-org/whisper.cpp), **MIT**. C++ with no
Python at all, runs well on Apple Silicon, and is the easier option to embed in
something that is not a Python program.

### The Piper licence trap

This is the one that will catch people, because most write-ups on the internet
still have it wrong.

Piper has split. The original [rhasspy/piper](https://github.com/rhasspy/piper)
is **MIT**. The maintained successor,
[OHF-Voice/piper1-gpl](https://github.com/OHF-voice/piper1-gpl), is
**GPL-3.0-or-later** — and that is what `pip install piper-tts` installs today
(version 1.9.3, confirmed against PyPI).

The reason is [espeak-ng](https://github.com/espeak-ng/espeak-ng), which Piper
uses for phonemisation and which is **GPL-3.0**. The newer package links it
honestly rather than keeping a permissive label.

If your friend is writing something for himself, none of this matters. If he
ever distributes the result, GPL-3.0 means the whole combined work must be
GPL-3.0 too, source included. Options:

- Accept it and release under GPL-3.0. Simplest, and fine for an open project.
- Run Piper as a separate process he does not distribute, and talk to it over a
  pipe or socket. This is the usual reading of the boundary, but it is a
  judgment call and not legal advice.
- Use a permissive TTS instead. [Coqui TTS](https://github.com/coqui-ai/TTS) is
  MPL-2.0 but the project is no longer maintained; the system voice via
  `pyttsx3` is permissive and sounds worse.

I am not a lawyer, and "is this linking or not" is exactly the question that
needs one if money or a company is involved.

## A minimal working pipeline

The shape the prototype used. Each stage feeds the next.

```
microphone → VAD → wake word → buffer until silence → STT → intent → action → TTS
 sounddevice  webrtcvad  openWakeWord                faster-whisper
```

Two things cost me real time, so they are worth passing on:

**faster-whisper wants a numpy float32 array.** Hand it a Python list and it
treats the argument as a file path, then fails somewhere inside the decoder
with an error that says nothing about the input. Audio from `sounddevice`
arrives as int16, so divide:

```python
import numpy as np
from faster_whisper import WhisperModel

model = WhisperModel("base.en", device="cpu", compute_type="int8")
audio = np.frombuffer(raw_int16_bytes, dtype=np.int16).astype(np.float32) / 32768.0
segments, _ = model.transcribe(audio, language="en", beam_size=1)
text = " ".join(s.text for s in segments).strip()
```

`int8` on CPU is several times faster than `float32` for a small accuracy cost.
`beam_size=1` matters more than the model size for latency.

**openWakeWord's API has moved.** The argument is `wakeword_model_paths`, not
`wakeword_models`. `download_models()` no longer exists in 0.6. The model files
carry a version suffix — `hey_jarvis_v0.1.onnx`, not `hey_jarvis.onnx` — and
there is no model for a phrase you invent, so pick one that ships or train your
own. Feed it an ndarray, not an `array.array`.

## Choosing, for a local AI on a computer

- **Accuracy first:** faster-whisper with `small.en` or `medium.en`, Silero VAD,
  Piper for speech. Needs a GPU to feel quick.
- **Raspberry Pi or old laptop:** Vosk with a small model, webrtcvad, the system
  voice. Runs in a few hundred MB.
- **No Python:** whisper.cpp, MIT, links into anything.
- **Distributing it:** keep Piper at arm's length, or go GPL-3.0 knowingly.

One caution about offline assistants generally. Recognition and speech are the
easy part and there are good free options for both. The hard part is
understanding what was said — the piece in this repo is deterministic pattern
matching, which is predictable and fast and cannot handle anything it was not
written for. A local LLM handles the open-ended case at the cost of latency and
a far larger download. Neither is wrong; they fail differently, and the choice
should be deliberate.
