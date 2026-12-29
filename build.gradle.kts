import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
    kotlin("jvm") version "2.5.0" apply false
    kotlin("plugin.serialization") version "2.5.0" apply false
}

subprojects {
    plugins.withId("org.jetbrains.kotlin.jvm") {
        // Bytecode 17: :core-protocol también lo consume la app de Android TV.
        extensions.configure<KotlinJvmProjectExtension> { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        tasks.withType<Test>().configureEach { useJUnitPlatform() }
    }
}
