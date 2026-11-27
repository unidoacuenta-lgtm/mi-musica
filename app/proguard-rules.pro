# Puentes JavaScript de los reproductores de YouTube y SoundCloud
-keepclassmembers class com.personal.mimusica.** {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface

# SDK de Spotify (App Remote): usa Gson con reflexión sobre sus tipos
-keep class com.spotify.** { *; }
-dontwarn com.spotify.**
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
-keep class * extends com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
