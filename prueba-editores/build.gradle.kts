plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.miapp.pruebaeditores"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "dev.miapp.pruebaeditores"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }

    // La APK de la prueba se compila en modo release (sin depuración), para que
    // Sora, que es código nativo de la app, no vaya más lento que en la app real.
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.webkit)
    implementation(platform(libs.sora.bom))
    implementation(libs.sora.editor)
    implementation(libs.sora.textmate)

    testImplementation(libs.junit)
}

val copiarGramaticas = tasks.register<Exec>("copiarGramaticas") {
    description = "Copia gramáticas y tema TextMate a los assets"
    workingDir = rootDir
    commandLine("bash", "scripts/copiar-gramaticas.sh")
    inputs.dir("assets-fuente")
    inputs.file(rootProject.file("scripts/copiar-gramaticas.sh"))
    outputs.dir("src/main/assets/textmate")
}

val construirWeb = tasks.register<Exec>("construirWeb") {
    description = "Compila los editores web (CodeMirror y Monaco) con Vite"
    workingDir = file("web")
    commandLine("bash", "-c", "npm ci --silent && npm run build")
    inputs.files("web/package.json", "web/package-lock.json", "web/vite.config.js", "web/verificar-sin-red.mjs")
    inputs.files(fileTree("web") { include("*.html") })
    inputs.dir("web/src")
    outputs.dir("src/main/assets/web")
}

tasks.named("preBuild") { dependsOn(copiarGramaticas, construirWeb) }
