import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin/JVM: key derivation, vault and export container formats, password generator.
// No Android dependency, so every test here runs on a plain JVM in CI.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Argon2id (Argon2BytesGenerator). AES-GCM and SecureRandom come from the platform.
    implementation(libs.bouncycastle.bcprov)
    testImplementation(libs.junit)
}

tasks.test {
    maxHeapSize = "1g"
    testLogging {
        events("failed")
        showStandardStreams = false
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
