# PixelDream release rules.
#
# LiteRT-LM (com.google.ai.edge.litertlm) ships NO consumer proguard rules and
# resolves its Java/Kotlin callbacks from C via JNI: nativeCreateConversation
# does GetMethodID/GetFieldID/NewObject by name on the callback objects and
# message/content structures. If R8 renames or removes any of those methods,
# libLiteRtLm.so gets null method ids and crashes with "JNI NewObject called
# with pending exception" (the Play "Broken Functionality" removal reason).
#
# The 0.14.x callback class names (LiteRtLmJni$JniMessageCallback etc.) were
# renamed in 0.21.0, which is exactly why the old callback-specific keep rules
# stopped covering the classes that are actually used. Keep the whole library:
# same pattern already used for ai.onnxruntime below.

-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**

# ONNX Runtime JNI bindings (same reason: native side resolves callbacks by name).
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
