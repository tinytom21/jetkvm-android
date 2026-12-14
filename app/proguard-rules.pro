# WebRTC calls into Java from native code by name, so keep it all as-is.
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**
