import java.net.URI

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Stockfish 17.1 NNUE networks. Shipped once as assets (shared across ABIs) instead of
// being INCBIN-embedded in every ABI's .so; copied to filesDir on first engine start.
val nnueNets = listOf("nn-1c0000000000.nnue", "nn-37f18f62d772.nnue")
val nnueDir = layout.projectDirectory.dir("nnue")

val fetchNnue by tasks.registering {
    description = "Downloads the Stockfish NNUE networks into core/engine/nnue"
    outputs.dir(nnueDir)
    doLast {
        val dir = nnueDir.asFile.apply { mkdirs() }
        nnueNets.forEach { name ->
            val f = File(dir, name)
            if (!f.exists() || f.length() < 1_000_000) {
                logger.lifecycle("Downloading $name")
                URI("https://tests.stockfishchess.org/api/nn/$name").toURL().openStream().use { input ->
                    f.outputStream().use { input.copyTo(it) }
                }
            }
        }
    }
}

android {
    namespace = "com.chesscoachy.engine"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = 26
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared", "-DCMAKE_BUILD_TYPE=Release")
            }
        }
    }

    sourceSets["main"].assets.srcDir(nnueDir)

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        // Always optimise the engine, even in debug builds of the app.
        debug { externalNativeBuild { cmake { arguments += "-DCMAKE_BUILD_TYPE=Release" } } }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

tasks.named("preBuild") { dependsOn(fetchNnue) }

// JNI bridge tests: point SF_JNI_DIR at a host build of libstockfish.so (+ the NNUE nets).
tasks.withType<Test>().configureEach {
    System.getenv("SF_JNI_DIR")?.let { systemProperty("java.library.path", it); environment("SF_JNI_DIR", it) }
}

dependencies {
    api(project(":core:chess"))
    implementation(libs.coroutines.android)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.coroutines.test)
}
