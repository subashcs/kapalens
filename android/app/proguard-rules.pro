# Kapalens release shrinking. Compose and AndroidX keep their own consumer rules.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# FileProvider is declared in the manifest and must stay reachable for camera capture and sharing.
-keep class androidx.core.content.FileProvider { *; }
