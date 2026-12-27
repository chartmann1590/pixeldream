# Pixeldream PR 100 Investigation: libonnxruntime4j_jni.so missing

Started: 2026-12-27
Task: Investigate why libonnxruntime4j_jni.so is missing


1. Checked core-model/build.gradle.kts - has onnxruntime-android:1.32.0 dependency
2. Checked app/build.gradle.kts - has abiFilters for arm64-v8a only
3. Found NsfwImageClassifier uses ONNX runtime
4. Next: Check the actual crash location and verify if native libs are present

5. Found ABI filter only includes "arm64-v8a" in app/build.gradle.kts line 84
6. No native .so files found in repo - they come from dependencies
7. The onnxruntime-android dependency should provide native libs for multiple ABIs
8. Problem: app restricts to arm64-v8a only, but onnxruntime may only have native libs for specific ABIs

Investigation summary so far:
- ONNX runtime 1.32.0 is included as a dependency
- ONNX runtime supports 4 ABIs: armeabi-v7a, arm64-v8a, x86, x86_64
- App only allows arm64-v8a via abiFilters
- The crash says libonnxruntime4j_jni.so is not found

Need to check:
1. What ABIs does the actual onnxruntime AAR contain?
2. Is the issue that the AAR doesn't have the right ABI, or that the app strips it?


KEY FINDING:
- Downloaded onnxruntime-android-1.32.0.aar from Maven Central
- AAR contains native libs for ALL 4 ABIs: arm64-v8a, armeabi-v7a, x86, x86_64
- Both libonnxruntime.so and libonnxruntime4j_jni.so are present for each ABI
- The AAR is NOT the problem

NEXT: Check if the app is actually packaging the native libs correctly

ROOT CAUSE IDENTIFIED:
Based on similar issue in commons-app/apps-android-commons#7610:
- The AAR contains native libs for ALL 4 ABIs (verified by downloading and checking)
- BUT the app only includes arm64-v8a via abiFilters in app/build.gradle.kts line 84
- When a user has a 32-bit device (armeabi-v7a) or x86/x86_64, the app has no matching native lib
- The ONNX runtime tries to load libonnxruntime4j_jni.so but fails because only arm64-v8a is packaged

SOLUTION:
Add all 4 ABIs to the abiFilters in app/build.gradle.kts to match what the ONNX runtime AAR provides:
- arm64-v8a
- armeabi-v7a  
- x86
- x86_64

This ensures all device types have the native libraries they need.

FIX APPLIED:
- Updated app/build.gradle.kts to include armeabi-v7a and x86_64 in abiFilters
- This ensures the app packages native libs for all common device architectures
- The onnxruntime-android AAR already contains libs for these ABIs (verified)

Next: Create result file with investigation findings

COMPLETED:
1. Identified root cause: ABI filter restricted to arm64-v8a only
2. Verified onnxruntime AAR contains all 4 ABIs
3. Applied fix: added armeabi-v7a and x86_64 to abiFilters
4. Committed changes
5. Created result JSON file

Task complete. Ready for runner to create PR.
