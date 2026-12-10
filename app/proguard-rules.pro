-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions

# youtubedl-android + Jackson mapper (critical for VideoInfo JSON deserialization)
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn org.apache.commons.io.**
-dontwarn java.nio.file.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# Kotlinx Serialization
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-dontwarn kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.velodl.app.data.**$$serializer { *; }
-keepclassmembers class com.velodl.app.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.velodl.app.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.velodl.app.data.** { *; }
