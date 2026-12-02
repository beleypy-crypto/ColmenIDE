import java.util.Properties
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "dev.colmenide.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "dev.colmenide.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 23
        versionName = "2.0.0"
    }

    // La clave de firma de las versiones publicadas NO está en el repositorio (es secreta). Gradle la busca en
    // el archivo que diga la variable COLMENIDE_FIRMA o en `firma.properties` de la raíz (ignorado por git), con
    // storeFile, storePassword, keyAlias y keyPassword. Sin ella, el release se firma con la clave de depuración
    // (sirve para probar, pero no se instala encima de las versiones publicadas). Ver docs/firma.md.
    val datosFirma = (System.getenv("COLMENIDE_FIRMA")?.let(::File) ?: rootProject.file("firma.properties"))
        .takeIf { it.isFile }
        ?.let { f -> Properties().apply { f.inputStream().use(::load) } }
    signingConfigs {
        if (datosFirma != null) {
            create("publicacion") {
                storeFile = File(datosFirma.getProperty("storeFile"))
                storePassword = datosFirma.getProperty("storePassword")
                keyAlias = datosFirma.getProperty("keyAlias")
                keyPassword = datosFirma.getProperty("keyPassword")
            }
        }
    }

    // Se instala como APK directo (sin Play Store): release sin ofuscar.
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (datosFirma != null) signingConfigs.getByName("publicacion") else signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
    }

    // La terminal de Termux trae libtermux.so para crear procesos locales; aquí los crea el puente.
    packaging {
        jniLibs {
            excludes += "**/libtermux.so"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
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
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.commonmark)
    implementation(libs.commonmark.tablas)
    implementation(libs.commonmark.tachado)
    implementation(platform(libs.sora.bom))
    implementation(libs.sora.editor)
    implementation(libs.sora.textmate)
    implementation(libs.termux.terminal.view)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    // Prueba de humo de las pantallas (Robolectric dibuja Compose sin teléfono).
    testImplementation(libs.robolectric) {
        // La parte nativa (gráficos y SQLite reales) no hace falta: la prueba usa el modo clásico.
        exclude(group = "org.robolectric", module = "nativeruntime-dist-compat")
    }
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}

/** Empaqueta el puente (puente/) en assets/puente/{puente.pyz,version} al compilar la app. */
abstract class EmpaquetarPuente : DefaultTask() {
    @get:InputFiles
    abstract val fuentes: ConfigurableFileCollection

    @get:Internal
    abstract val raizPuente: DirectoryProperty

    @get:OutputDirectory
    abstract val salida: DirectoryProperty

    @get:Inject
    abstract val ejecutor: ExecOperations

    @TaskAction
    fun empaquetar() {
        val destino = salida.get().asFile.resolve("puente")
        destino.deleteRecursively()
        destino.mkdirs()
        val raiz = raizPuente.get().asFile
        ejecutor.exec {
            commandLine("python3", raiz.resolve("tools/empaquetar.py").path, "--salida", destino.resolve("puente.pyz").path)
        }
        val version = Regex("VERSION = \"([^\"]+)\"")
            .find(raiz.resolve("src/puente/__init__.py").readText())
            ?.groupValues?.get(1)
            ?: throw GradleException("No se encontró VERSION en puente/src/puente/__init__.py")
        destino.resolve("version").writeText(version + "\n")
    }
}

val empaquetarPuente = tasks.register<EmpaquetarPuente>("empaquetarPuente") {
    val raiz = rootProject.layout.projectDirectory.dir("puente")
    raizPuente.set(raiz)
    fuentes.from(raiz.asFileTree.matching { include("src/**/*.py", "tools/*.py") })
}

/** Copia gramáticas y temas TextMate (npm) y app/textmate/ a assets/textmate al compilar. */
abstract class CopiarGramaticas : DefaultTask() {
    @get:InputFiles
    abstract val fuentes: ConfigurableFileCollection

    @get:Internal
    abstract val raiz: DirectoryProperty

    @get:OutputDirectory
    abstract val salida: DirectoryProperty

    @get:Inject
    abstract val ejecutor: ExecOperations

    @TaskAction
    fun copiar() {
        ejecutor.exec {
            commandLine("bash", raiz.get().asFile.resolve("scripts/copiar-gramaticas.sh").path, salida.get().asFile.resolve("textmate").path)
        }
    }
}

val copiarGramaticas = tasks.register<CopiarGramaticas>("copiarGramaticas") {
    raiz.set(rootProject.layout.projectDirectory)
    fuentes.from(rootProject.file("scripts/copiar-gramaticas.sh"), layout.projectDirectory.dir("textmate"))
}

androidComponents {
    onVariants { variante ->
        variante.sources.assets?.addGeneratedSourceDirectory(empaquetarPuente, EmpaquetarPuente::salida)
        variante.sources.assets?.addGeneratedSourceDirectory(copiarGramaticas, CopiarGramaticas::salida)
    }
}

// GramaticasTest revisa los assets generados.
tasks.withType<Test>().configureEach { dependsOn(copiarGramaticas) }
