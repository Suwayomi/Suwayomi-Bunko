# Libraries ship their own rules (Compose, AndroidX, WorkManager, kotlinx.serialization, coroutines, Ktor,
# OkHttp). This file only holds what the app itself needs; R8 shrinks, optimises and obfuscates the rest.
# Release builds keep mapping.txt (android/build/outputs/mapping/release/): it ships with each release, for
# reading stack traces (retrace).

# Readable stack traces through the mapping file.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Voyager saves the navigator's screens with Java serialization while the process is gone. Kotlin objects and
# data objects come back through readResolve, so they stay one instance.
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}
