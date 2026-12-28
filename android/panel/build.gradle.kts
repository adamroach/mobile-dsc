import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    explicitApi()
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

// Captured from dscd for the iOS client.
sourceSets.test {
    resources.srcDir("../../ios/DSCKit/Tests/DSCKitTests/Fixtures")
}

dependencies {
    api(libs.coroutines.core)
    api(libs.serialization.json)
    api(libs.okhttp)
    implementation(libs.okhttp.coroutines)

    testImplementation(kotlin("test-junit5"))
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}

tasks.test {
    useJUnitPlatform()
    inputs.property("integration", providers.environmentVariable("DSC_INTEGRATION").orElse(""))
    // The backend's answers aren't an input Gradle can see.
    if (providers.environmentVariable("DSC_INTEGRATION").isPresent) outputs.upToDateWhen { false }
}
