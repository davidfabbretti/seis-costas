import java.util.Properties

plugins { id("com.android.application") }

fun properties(path: String) = Properties().apply { rootProject.file(path).takeIf { it.exists() }?.inputStream()?.use(::load) }
// Dirección que aparece escrita la primera vez. Para otra: -Pservidor=http://192.168.0.10:8090
val server = providers.gradleProperty("servidor").getOrElse("https://seiscostas.aplicativos.com.ar")
val signing = properties("firma.properties")

android {
    namespace = "ar.seiscostas.tv"
    compileSdk = 35
    buildFeatures { buildConfig = true }
    defaultConfig {
        applicationId = "ar.seiscostas.tv"
        minSdk = 23
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
        buildConfigField("String", "SERVER", "\"$server\"")
    }
    if (!signing.isEmpty) signingConfigs.create("release") {
        storeFile = rootProject.file("firma.jks")
        storePassword = signing.getProperty("clave")
        keyAlias = "seiscostas"
        keyPassword = signing.getProperty("clave")
    }
    buildTypes.named("release") { signingConfig = signingConfigs.findByName("release") }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

dependencies { implementation("androidx.webkit:webkit:1.14.0") }
