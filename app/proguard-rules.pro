# 保留 Activity 类名和 native 方法名，匹配 native_bridge.cpp 中的静态 JNI 入口。
-keep class com.garylab.bbkemulator.MainActivity {
    native <methods>;
}

# LPC Lab uses sherpa-onnx through reflection so Release obfuscation must keep names.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**
