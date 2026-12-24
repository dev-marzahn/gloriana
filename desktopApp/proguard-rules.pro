-optimizations !field/specialization/type,!method/specialization/parametertype,!method/specialization/returntype
-keep,allowshrinking,allowobfuscation class androidx.compose.material3.**Defaults { *; }

-keepclasseswithmembers class androidx.sqlite.driver.bundled.** {
    native <methods>;
}
-keep class androidx.sqlite.SQLiteException {
    <init>(java.lang.String);
}

-keepclasseswithmembers class com.dokar.quickjs.** {
    native <methods>;
}
-keep,allowoptimization class com.dokar.quickjs.QuickJs { *; }
-keep,allowoptimization class com.dokar.quickjs.QuickJsException { *; }
-keep,allowoptimization class com.dokar.quickjs.MemoryUsage { *; }
-keep,allowoptimization class com.dokar.quickjs.binding.JsProperty { *; }
-keep,allowoptimization class com.dokar.quickjs.binding.JsFunction { *; }
-keep,allowoptimization class com.dokar.quickjs.binding.JsObject { *; }
-keep,allowoptimization class kotlin.UByteArray

-keep class com.google.crypto.tink.proto.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessage { *; }
-dontwarn com.google.api.client.http.**
-dontwarn org.conscrypt.**

-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.Library { *; }
-keep class * extends com.sun.jna.Structure { *; }
-keep class com.github.javakeyring.** { *; }
-keep class de.swiesend.secretservice.** { *; }
-keep class org.freedesktop.dbus.** { *; }

-dontwarn okhttp3.internal.platform.**
-dontwarn okhttp3.internal.graal.**
-dontwarn org.graalvm.nativeimage.**
-dontwarn com.oracle.svm.core.annotate.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.openjsse.**

-dontwarn org.cef.**
-dontwarn com.jetbrains.cef.**
-keep class dev.marzahn.gloriana.ui.rendering.web.** extends org.cef.handler.** { *; }
-keep class dev.marzahn.gloriana.ui.rendering.web.** implements org.cef.handler.** { *; }
-keep class dev.marzahn.gloriana.desktop.janitor.DesktopJanitorSignInHelperMainKt {
    public static void main(java.lang.String[]);
}
-keep class dev.marzahn.gloriana.desktop.janitor.** extends org.cef.handler.** { *; }
-keep class dev.marzahn.gloriana.desktop.janitor.** implements org.cef.handler.** { *; }
