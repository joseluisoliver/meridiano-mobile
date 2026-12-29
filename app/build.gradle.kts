plugins {
    alias(libs.plugins.kmp)
    alias(libs.plugins.android)
    alias(libs.plugins.serialization)
    alias(libs.plugins.compose)
    alias(libs.plugins.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// Include the original export in each binary, without a platform resource loader.
val generateDemo by tasks.registering {
    val source = rootProject.layout.projectDirectory.file("demo.json")
    val output = layout.buildDirectory.dir("generated/demo")
    inputs.file(source)
    outputs.dir(output)
    doLast {
        val bytes = source.asFile.readBytes().joinToString(",")
        val file = output.get().file("es/meridiano/domain/DemoSource.kt").asFile
        file.parentFile.mkdirs()
        file.writeText("package es.meridiano.domain\ninternal val DEMO = byteArrayOf($bytes).decodeToString()\n")
    }
}

kotlin {
    androidTarget()
    jvm("desktop")
    listOf(iosX64(), iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "Shared"
            isStatic = true
            binaryOption("bundleId", "es.meridiano.shared")
        }
    }
    sourceSets {
        commonMain { kotlin.srcDir(generateDemo) }
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(libs.icons)
            implementation(libs.viewmodel)
            implementation(libs.koin)
            implementation(libs.coroutines)
            implementation(libs.json)
            implementation(libs.datetime)
            implementation(libs.ktor.core)
            implementation(libs.room)
            implementation(libs.sqlite)
        }
        androidMain.dependencies {
            implementation(libs.android.activity)
            implementation(libs.ktor.okhttp)
        }
        iosMain.dependencies { implementation(libs.ktor.darwin) }
        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.ktor.okhttp)
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.test.coroutines)
            implementation(libs.ktor.mock)
        }
        val desktopTest by getting {
            dependencies {
                implementation(libs.junit)
                @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
                implementation(compose.uiTest)
            }
        }
    }
}

android {
    namespace = "es.meridiano"
    compileSdk = 35
    defaultConfig {
        applicationId = "es.meridiano.mobile"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
    buildFeatures { buildConfig = true }
    packaging.resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/INDEX.LIST")
}

room { schemaDirectory("$projectDir/schemas") }
dependencies {
    listOf("Android", "IosX64", "IosArm64", "IosSimulatorArm64", "Desktop").forEach {
        add("ksp$it", libs.processor)
    }
}

// On a clean Mac, KSP2 needs the Kotlin/Native standard library before Room inspects suspend DAOs.
tasks.matching { it.name.startsWith("kspKotlinIos") }.configureEach {
    dependsOn(rootProject.tasks.matching { it.name == "commonizeNativeDistribution" })
}
