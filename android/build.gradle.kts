import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Robolectric 跑测试要用的 Android 14 框架 jar：交给 Gradle 统一下载（有缓存和重试），
// 测试 JVM 走离线模式从 build/robolectric-deps 取——CI 上 Robolectric 自带下载器直连 repo1.maven.org
// 时好时坏（2026-12-15 v1.0.1 的 CI 就栽在 Failed to fetch maven artifact android-all-instrumented）。
val robolectricRuntime by configurations.creating

val prepareRobolectricDeps = tasks.register<Copy>("prepareRobolectricDeps") {
    from(robolectricRuntime)
    into(layout.buildDirectory.dir("robolectric-deps"))
}

android {
    namespace = "com.xyblu.plasticframe"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.xyblu.plasticframe"
        minSdk = 30
        targetSdk = 36
        versionCode = 9
        versionName = "1.1.4"
    }

    signingConfigs {
        // Release 签名：一把独立于本地调试签名的 release key（keytool 生成）。
        // 本地放在 keys/plasticframe-release.keystore（整个 keys/ 目录已被 .gitignore 忽略）；
        // GitHub Actions 从 Secrets 解码到同一路径再构建。
        // 参数优先读环境变量（CI 注入），其次读 keys/keystore.properties（本地用）。
        create("release") {
            val props = Properties()
            val propFile = rootProject.file("keys/keystore.properties")
            if (propFile.exists()) propFile.inputStream().use { props.load(it) }
            fun value(name: String): String? {
                val v: String? = System.getenv(name) ?: props.getProperty(name)
                return v?.takeIf { it.isNotBlank() }
            }
            val storeRel = value("RELEASE_KEYSTORE_FILE") ?: "keys/plasticframe-release.keystore"
            val store = rootProject.file(storeRel)
            if (store.exists()) {
                storeFile = store
                storePassword = value("RELEASE_STORE_PASSWORD")
                keyAlias = value("RELEASE_KEY_ALIAS") ?: "plasticframe"
                keyPassword = value("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { t ->
                t.dependsOn(prepareRobolectricDeps)
                t.systemProperty("robolectric.offline", "true")
                t.systemProperty(
                    "robolectric.dependency.dir",
                    layout.buildDirectory.dir("robolectric-deps").get().asFile.absolutePath,
                )
                t.maxHeapSize = "2g"
            }
        }
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")

    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation(platform("androidx.compose:compose-bom:2025.06.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")

    robolectricRuntime("org.robolectric:android-all-instrumented:14-robolectric-10818077-i7")
}
