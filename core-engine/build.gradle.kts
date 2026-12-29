plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}
dependencies {
    api(project(":core-protocol"))
    testImplementation(kotlin("test"))
}
