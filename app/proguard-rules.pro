# Règles ProGuard / R8 pour Cale 1.0.0
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Service utilisateur AIDL Shizuku (instancié par réflexion dans le processus shell)
-keep class com.gabrielifrim.cale.core.shizuku.IShizukuFsService** { *; }
-keep class com.gabrielifrim.cale.core.shizuku.ShizukuFsUserService { *; }
-keep class rikka.shizuku.** { *; }

# Composants Android exposés
-keep class com.gabrielifrim.cale.provider.CaleDocumentsProvider { *; }
-keep class com.gabrielifrim.cale.service.FileOperationService { *; }

# Modèles kotlinx.serialization (routes Navigation, onglets, SAF, corbeille, fil Shizuku)
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class com.gabrielifrim.cale.** {
    *** Companion;
}
-keepclasseswithmembers class com.gabrielifrim.cale.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Dépendances archives pur JVM (classes optionnelles JVM desktop non présentes sur Android)
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.junrar.**
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
-dontwarn org.slf4j.**
