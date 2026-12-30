# The core's answers are decoded by kotlinx.serialization; keep the generated serializers.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.gracefultools.astrid.** { *** Companion; }
-keepclasseswithmembers class com.gracefultools.astrid.** { kotlinx.serialization.KSerializer serializer(...); }
# Credential Manager finds its Play services provider by class name (AATD-28).
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
