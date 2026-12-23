# kotlinx.serialization ships its own consumer rules; keep the persisted model names stable.
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class com.liquidglass.launcher.model.**$$serializer { *; }
-keepclassmembers class com.liquidglass.launcher.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.liquidglass.launcher.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Self-update manifest (read with its generated serializer) and the installer's status receiver.
-keep,includedescriptorclasses class com.liquidglass.launcher.update.**$$serializer { *; }
-keepclassmembers class com.liquidglass.launcher.update.** {
    *** Companion;
}
