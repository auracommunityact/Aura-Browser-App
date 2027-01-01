# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Preserve Google Play Services FIDO2 / WebAuthn Parcelable & API classes (prevents BadParcelableException)
-keep class com.google.android.gms.fido.** { *; }
-keepnames class com.google.android.gms.fido.**
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}

# Preserve Android Credential Manager & Play Services Auth credential classes
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Preserve Mozilla GeckoView WebAuthn & JNI bridge classes
-keep class org.mozilla.gecko.WebAuthnCredentialManager { *; }
-keep class org.mozilla.gecko.WebAuthnCredentialManager$* { *; }
-keep class org.mozilla.geckoview.WebAuthnTokenManager { *; }
-keep class org.mozilla.gecko.util.WebAuthnUtils { *; }
-keep class org.mozilla.gecko.util.WebAuthnUtils$* { *; }

# Preserve VEYRA local llama.cpp JNI bridge and streaming callbacks
-keep class com.example.ai.nativebridge.VeyraLlamaNative { *; }
-keep class com.example.ai.nativebridge.TokenStreamCallback { *; }
-keepclasseswithmembernames class com.example.ai.nativebridge.** {
    native <methods>;
}

# Preserve SQLCipher native bindings for encrypted local AI chat storage
-keep class net.zetetic.** { *; }
-keep class net.zetetic.database.** { *; }
-keepclasseswithmembernames class net.zetetic.** {
    native <methods>;
}

# Preserve Google Mobile Ads SDK classes if R8/minify is enabled in future builds
-keep public class com.google.android.gms.ads.** {
    public *;
}
-keep public class com.google.ads.** {
    public *;
}

# Preserve Google Play In-App Updates SDK classes if R8/minify is enabled in future builds
-keep class com.google.android.play.core.appupdate.** { *; }
-keep class com.google.android.play.core.install.** { *; }
