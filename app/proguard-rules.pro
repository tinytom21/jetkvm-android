# WebRTC's native code looks up these Java classes and methods by name (JNI), so keep
# them exactly as they are. org.jni_zero is WebRTC's JNI glue; stripping it crashes the
# app as soon as WebRTC loads.
-keep class org.webrtc.** { *; }
-keep class org.jni_zero.** { *; }
-dontwarn org.webrtc.**
-dontwarn org.jni_zero.**
