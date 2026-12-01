# R8 rules for release builds. Room, Glance, OkHttp and kotlinx.serialization ship their own consumer rules.
# Keep line numbers so crash stack traces stay readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
