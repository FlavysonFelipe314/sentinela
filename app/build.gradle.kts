plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.sentinela.app"
    compileSdk = 36
    buildToolsVersion = "36.1.0"
    defaultConfig {
        applicationId = "dev.sentinela.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 9
        versionName = "0.8.1"
        // Endereço do serviço em servidor/. Sem ele, o app funciona e a conversa com IA não aparece.
        val server = providers.gradleProperty("servidor").getOrElse(if (providers.gradleProperty("emulador").isPresent) "http://10.0.2.2:8787" else "").trimEnd('/')
        require(server.isEmpty() || server.startsWith("https://") || "10.0.2.2" in server) { "O servidor precisa usar https" }
        buildConfigField("String", "SERVIDOR", "\"$server\"")
        ndk {
            // -Pemulador gera um APK para o emulador do PC; o do celular fica só com ARM.
            abiFilters += if (providers.gradleProperty("emulador").isPresent) setOf("x86_64") else setOf("arm64-v8a", "armeabi-v7a")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    androidResources { noCompress += "onnx" }
    buildFeatures { compose = true; buildConfig = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "1g"
            it.systemProperty("screenshots.dir", layout.buildDirectory.dir("telas").get().asFile.path)
        }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2025.10.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.camera:camera-camera2:1.5.1")
    implementation("androidx.camera:camera-lifecycle:1.5.1")
    implementation("androidx.camera:camera-view:1.5.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
