# Minimal safe ProGuard/R8 rules for Event Radar V2.4
-keep class com.yashpandit.eventradar.reminders.** { *; }
-keep class com.yashpandit.eventradar.widget.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
