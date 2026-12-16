import org.jetbrains.compose.desktop.application.dsl.TargetFormat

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
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "PlasticFrame"
            packageVersion = "1.1.1"
            description = "PlasticFrame Desktop - local photo organizer"
            vendor = "xyblue135"
            copyright = "Copyright xyblue135"
            windows {
                menuGroup = "PlasticFrame"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "6d2f6f8b-8e5e-4b6a-9a5e-0f0f7f6d1a01"
            }
        }
    }
}
