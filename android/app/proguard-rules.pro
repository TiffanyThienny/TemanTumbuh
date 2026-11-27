# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class id.temantumbuh.app.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class id.temantumbuh.app.**$$serializer { *; }

# Retrofit service interfaces (suspend functions + generic envelopes)
-keep,allowobfuscation interface id.temantumbuh.app.data.api.** { *; }
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep class id.temantumbuh.app.domain.model.** { *; }
