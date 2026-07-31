# kotlinx.serialization keeps its metadata in @Serializable classes; without
# this the generated serializers are stripped in release builds.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.mixednuts.nutplayer.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.mixednuts.nutplayer.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Retrofit interfaces are referenced reflectively.
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
