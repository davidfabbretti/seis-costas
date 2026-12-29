plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}
dependencies {
    api(project(":core-engine"))
    testImplementation(kotlin("test"))
}
