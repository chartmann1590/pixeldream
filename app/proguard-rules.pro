# Add project specific ProGuard rules here.

# ONNX Runtime (on-device image safety check): its native code looks up these Java classes
# by name, so they must not be renamed or removed.
-keep class ai.onnxruntime.** { *; }
