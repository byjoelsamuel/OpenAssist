# The system instantiates these by name from the manifest, so R8 must not
# rename or remove them. AGP keeps manifest-referenced classes, but the voice
# interaction entry points are the difference between a working assistant and
# one that silently never starts, so they are named explicitly.
-keep class dev.openassist.assistant.OpenAssistVoiceService { *; }
-keep class dev.openassist.assistant.OpenAssistSessionService { *; }
-keep class dev.openassist.assistant.OpenAssistSession { *; }
-keep class dev.openassist.assistant.OpenAssistRecognitionService { *; }
-keep class dev.openassist.assistant.AssistActivity { *; }
-keep class dev.openassist.SetupActivity { *; }
-keep class dev.openassist.TimerReceiver { *; }

# Inflated from XML by name.
-keep class dev.openassist.ui.OrbView { *; }

# Platform callbacks invoked reflectively by the framework.
-keepclassmembers class * extends android.service.voice.VoiceInteractionSession {
    public *** on*(...);
}

# Keep source file and line numbers so a crash report from Play is readable,
# and hide the original file name. No crash reporting ships in the app; these
# are for the stack traces Android itself collects.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
