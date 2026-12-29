# org.json and the platform crypto are part of Android; nothing in the app is reflected on.
-dontwarn org.jetbrains.annotations.**
# TiviBro on this phone, found by name (local/Local.kt).
-keep class * implements app.tivibro.phone.local.LocalEngine { <init>(); }
