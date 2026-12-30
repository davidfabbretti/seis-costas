plugins { kotlin("jvm") }
dependencies {
    api(project(":core-persistence"))
    implementation("org.xerial:sqlite-jdbc:3.55.0.0")
    testImplementation(kotlin("test"))
}
