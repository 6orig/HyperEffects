// Compile-only signatures of the public Xposed API. LSPosed supplies the real classes at runtime.
plugins { `java-library` }

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
