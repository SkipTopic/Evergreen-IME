# R8 shrinking rules for Evergreen IME (minSdk 6).
# App classes are referenced from AndroidManifest.xml / layouts / prefs.xml,
# keep them as-is (same rules as 常青 AI).
-keep class com.skiptopic.evergreen.** { *; }

# SpongyCastle is only used through its lightweight TLS/crypto API;
# unused JCE provider / x509 helper classes can be stripped.
-dontwarn org.spongycastle.**
-dontwarn javax.**
