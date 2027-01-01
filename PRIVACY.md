# Privacy policy

**OpenAssist**, package `dev.openassist`.
Last updated 1 January 2027.

## The short version

OpenAssist collects nothing, stores nothing about you, and sends nothing
anywhere. It has no server, no account, and no analytics.

## What is enforced, not just promised

OpenAssist does not hold Android's `INTERNET` permission. The operating system
therefore refuses the app network access outright — this is not a policy the
app chooses to follow but a restriction it cannot bypass. The build fails if
anything adds that permission, and the signed release is checked again before
publication.

You can verify this yourself on the APK you installed:

```
aapt dump permissions openassist-android.apk
```

## Permissions, and what each is for

| Permission | Why | Notes |
|---|---|---|
| Microphone (`RECORD_AUDIO`) | To hear your request | Audio is passed to Android's on-device recogniser and discarded. It is never recorded, stored or transmitted by OpenAssist. |
| Contacts (`READ_CONTACTS`) | Optional. To turn "call Mum" into a number | Read only at the moment you ask to call or message someone by name. Never copied, stored or transmitted. Decline it and everything else still works. |

OpenAssist deliberately does **not** request permission to place calls or send
messages. When you ask it to, it opens your dialer or messaging app with the
details filled in, and you choose whether to proceed.

## Speech recognition

Speech is recognised using Android's on-device recogniser
(`createOnDeviceSpeechRecognizer`), which runs locally on your phone.

If your phone has no on-device recognition available, OpenAssist tells you and
declines to listen. It will not fall back to a recogniser that may send your
voice to a server.

The recogniser and the text-to-speech voice are components of your phone's
operating system, supplied by your device manufacturer or Google, running in
their own processes under their own terms. OpenAssist cannot make commitments
about software it does not ship.

## What leaves your phone

One thing, and only when you ask for it.

Saying "search for…" hands your query to your browser, which then does what
browsers do. OpenAssist says out loud and on screen that this is happening.
Asking for directions similarly hands the place name to your maps app. In both
cases the other app does the network access under its own privacy policy;
OpenAssist still has none.

## What is stored

One setting: whether the introduction has been shown. Nothing else. No
transcripts, no audio, no history, no identifiers.

Uninstalling removes it.

## Children

OpenAssist collects no data from anyone, of any age.

## Changes

Material changes to this policy will appear in the repository's history, which
is public. The file is dated above.

## Contact

Open an issue at https://github.com/byjoelsamuel/OpenAssist/issues
