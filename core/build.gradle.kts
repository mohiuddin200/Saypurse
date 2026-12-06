// Plain Kotlin: the Agent, speech clients and domain rules, testable without a phone.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    api("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation(kotlin("test"))
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}

tasks.test { useJUnitPlatform() }

// Runs the Utterance test set against the real DeepSeek API using keys from secrets.env.
// ./gradlew :core:golden            (all cases)
// ./gradlew :core:golden -Ponly=12  (one case)
// ./gradlew :core:golden -Pgemini    (free mode: Gemini instead of DeepSeek)
tasks.register<JavaExec>("golden") {
    group = "verification"
    description = "Run the Utterance test set against DeepSeek"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("app.saypurse.core.GoldenRunnerKt")
    workingDir = rootDir
    args = listOfNotNull(project.findProperty("only")?.toString())
    if (project.hasProperty("gemini")) environment("SAYPURSE_AGENT", "gemini")
}
