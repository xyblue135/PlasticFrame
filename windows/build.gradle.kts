plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.foundation)
    implementation(compose.ui)
    implementation(compose.animation)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation(compose.desktop.uiTestJUnit4)
}

compose.desktop {
    application {
        mainClass = "com.xyblu.plasticframe.desktop.MainKt"
        nativeDistributions {
            packageName = "PlasticFrame"
            packageVersion = "1.1.2"
            description = "PlasticFrame Desktop - local photo organizer"
            vendor = "xyblue135"
            copyright = "Copyright xyblue135"
        }
    }
}
