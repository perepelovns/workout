import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Учётки подписи читаются из gitignored-файла app/keystore.properties.
// Если файла нет — используется fallback на жёстко заданный my-release-key.jks
// (хранится в репозитории для возможности сборки release без локального конфига).
val keystorePropsFile = rootProject.file("app/keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

// Robolectric распаковывает нативные библиотеки (Skia) в java.io.tmpdir, а /tmp на SberOS
// смонтирован с noexec — туда .so не смаппится. Для тестового JVM tmpdir переезжает в build/.
val robolectricTmp = layout.buildDirectory.dir("tmp-test").get().asFile

android {
    namespace = "com.fitdev.workout"
    compileSdk = 36

    signingConfigs {
        // Приоритет: keystore.properties (локальный, gitignored), fallback — жёстко заданный
        // локальный keystore для релиза. Это позволяет и хранить конфиг в VCS, и
        // собирать release-версии без keystore.properties (unsigned).
        if (keystoreProps.getProperty("storeFile").isNullOrEmpty()) {
            // Fallback: жёстко заданный keystore из репозитория
            create("release") {
                storeFile = file("my-release-key.jks")
                storePassword = "android123"
                keyAlias = "my-key-alias"
                keyPassword = "android123"
            }
        }
        // Если keystore.properties задан, создаём release-конфиг из него
        keystoreProps.getProperty("storeFile")?.let { storeFilePath ->
            create("release") {
                storeFile = rootProject.file(storeFilePath)
                storePassword = requireNotNull(keystoreProps.getProperty("storePassword")) {
                    "В app/keystore.properties отсутствует storePassword"
                }
                keyAlias = requireNotNull(keystoreProps.getProperty("keyAlias")) {
                    "В app/keystore.properties отсутствует keyAlias"
                }
                keyPassword = requireNotNull(keystoreProps.getProperty("keyPassword")) {
                    "В app/keystore.properties отсутствует keyPassword"
                }
            }
        }
    }

    defaultConfig {
        applicationId = "com.fitdev.workout"
        minSdk = 30
        targetSdk = 36
        versionCode = 4
        versionName = "2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Подписываем release-конфиг (из keystore.properties или fallback)
            signingConfigs.findByName("release")?.let { signingConfig = it }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            // Robolectric нужны реальные ресурсы приложения (манифест, темы)
            isIncludeAndroidResources = true
            all {
                // Compose-рендеринг и sandbox'ы Robolectric не влезают в дефолтные 512m
                it.maxHeapSize = "2g"
                // Скриншот-тесты включаются только явно: -PcaptureScreenshots=true
                it.systemProperty(
                    "captureScreenshots",
                    (project.findProperty("captureScreenshots") ?: "false").toString()
                )
                // обход noexec на /tmp: нативные библиотеки распаковываются в build/tmp-test
                it.systemProperty("java.io.tmpdir", robolectricTmp.absolutePath)
                it.doFirst { robolectricTmp.mkdirs() }
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    // Скриншот-тесты экранов на JVM (Robolectric + Compose UI test), см. ScreenShotsTest
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// Run unit tests as part of check task
tasks.named("check") {
    dependsOn("testDebugUnitTest")
}