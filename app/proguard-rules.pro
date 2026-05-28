# 保留 Activity 类名和 native 方法名，匹配 native_bridge.cpp 中的静态 JNI 入口。
-keep class com.garylab.bbkemulator.MainActivity {
    native <methods>;
}
