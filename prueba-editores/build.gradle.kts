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

    buildFeatures {
        compose = true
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
    implementation(platform(libs.sora.bom))
    implementation(libs.sora.editor)
    implementation(libs.sora.textmate)

    testImplementation(libs.junit)
}

val copiarGramaticas by tasks.registering(Exec::class) {
    description = "Copia gramáticas y tema TextMate a los assets"
    workingDir = rootDir
    commandLine("bash", "scripts/copiar-gramaticas.sh")
    inputs.dir("assets-fuente")
    inputs.file(rootProject.file("scripts/copiar-gramaticas.sh"))
    outputs.dir("src/main/assets/textmate")
}

tasks.named("preBuild") { dependsOn(copiarGramaticas) }
