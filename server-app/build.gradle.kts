plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    application
}
val ktor = "3.6.3"
dependencies {
    implementation(project(":core-ai"))
    implementation(project(":core-persistence"))
    implementation(project(":core-profiles"))
    implementation("io.ktor:ktor-server-cio:$ktor")
    implementation("io.ktor:ktor-server-websockets:$ktor")
    implementation("io.ktor:ktor-server-content-negotiation:$ktor")
    implementation("io.ktor:ktor-serialization-kotlinx-json:$ktor")
    implementation("io.nayuki:qrcodegen:1.8.0")
    runtimeOnly("ch.qos.logback:logback-classic:1.6.10")
    testImplementation(kotlin("test"))
    testImplementation("io.ktor:ktor-server-test-host:$ktor")
    testImplementation("io.ktor:ktor-client-websockets:$ktor")
}
application { mainClass = "ar.seiscostas.server.MainKt" }
tasks.processResources { from(rootProject.file("web-client")) { into("web") } }
