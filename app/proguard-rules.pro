# Keep kotlinx.serialization models & serializers for R8 release builds
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.latent.model.**$$serializer { *; }
-keep,includedescriptorclasses class com.example.latent.widget.**$$serializer { *; }
-keepclassmembers class com.example.latent.model.** {
    *** Companion;
}
-keepclassmembers class com.example.latent.widget.** {
    *** Companion;
}

# Keep AppWidgetProvider classes
-keep public class * extends android.appwidget.AppWidgetProvider
