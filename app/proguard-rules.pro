# Keep AndroidX ViewModels (reflective construction via ViewModelProvider; covers AndroidViewModel)
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}

# Keep JNI entry points & callbacks (QuickJS, zstd, terminal PTY)
-keep class xin.dshaa.core.js.NativeQuickJs { *; }
-keep class xin.dshaa.core.js.JsNativeBridge { *; }
-keep class com.github.luben.zstd.** { *; }
-keep class com.ai.assistance.operit.terminal.Pty { *; }
-keep class com.ai.assistance.operit.terminal.provider.UbuntuDocumentsProvider { <init>(...); }

# Keep ServiceLoader providers (NativeShellProvider)
-keep class * implements xin.dshaa.ui.shellapi.NativeShellProvider { *; }
-keep interface xin.dshaa.ui.shellapi.NativeShellProvider { *; }

# Keep WebView @JavascriptInterface methods
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep Liquid Glass backdrop & shapes classes (AGSL shaders & Compose modifier nodes)
-keep class com.kyant.backdrop.** { *; }
-keep class com.kyant.shapes.** { *; }

# Keep Shizuku & Shower AIDL/Binder interfaces and providers
-keep class * extends android.os.Binder { *; }
-keep class * implements android.os.IInterface { *; }
-keep class rikka.shizuku.ShizukuProvider { *; }
-keep class com.ai.assistance.shower.** { *; }
-keep class com.ai.assistance.showerclient.** { *; }

# Apache SSHD / FTPServer reflective service providers (optional runtime dependencies)
-dontwarn org.apache.sshd.**
-dontwarn org.apache.ftpserver.**
-dontwarn org.apache.mina.**
-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.impl.**
-keepclassmembers class org.apache.sshd.** { <init>(...); }
-keepclassmembers class org.apache.ftpserver.** { <init>(...); }

# Keep kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class xin.dshaa.**$$serializer { *; }
-keepclassmembers class xin.dshaa.** {
    *** Companion;
}
-keepclasseswithmembers class xin.dshaa.** {
    kotlinx.serialization.KSerializer serializer(...);
}
