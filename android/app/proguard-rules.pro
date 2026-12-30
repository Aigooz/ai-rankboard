-keep class com.ai.rankboard.data.** { *; }
-keep class com.ai.rankboard.ui.chronicle.ModelDirectory { *; }
-keep class com.ai.rankboard.ui.chronicle.DirectoryModel { *; }

# Gson reflects on generic types (e.g. the TypeToken subclasses used by the
# startup snapshot parser); R8 must retain their generic signatures.
-keepattributes Signature
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
