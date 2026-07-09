# ONNX Runtime uses JNI; keep its classes so reflection/native bindings survive R8.
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
