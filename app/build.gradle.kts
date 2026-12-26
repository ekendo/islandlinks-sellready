import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.yournerds.sellready"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.yournerds.sellready"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.0.0"
    }

    // Exclude the encrypted dependency block. Track dependencies in the external SBOM.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // Keep revision provenance in the CI report, independent of checkout layout.
    buildTypes.getByName("release").vcsInfo.include = false

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions { unitTests.isIncludeAndroidResources = true }

    lint {
        abortOnError = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation("com.google.zxing:core:3.5.3")
    implementation(project(":core-domain"))
    implementation(project(":core-database"))
    implementation(project(":core-i18n"))
    implementation(project(":adapter-export"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
    constraints {
        testImplementation("org.bouncycastle:bcprov-jdk18on:1.85") {
            because("Use the patched provider in Robolectric host tests")
        }
    }
}

tasks.register("writeRuntimeInventory") {
    val inventory = layout.buildDirectory.file("reports/m0/runtime-components.tsv")
    outputs.file(inventory)
    outputs.upToDateWhen { false }

    doLast {
        val forbiddenGroups = listOf(
            "com.google.android.gms",
            "com.google.firebase",
            "com.google.mlkit",
            "com.android.billingclient",
            "com.google.android.play",
            "com.google.ads",
            "com.facebook.android",
            "com.appsflyer",
            "com.adjust.sdk",
        )
        val variants = listOf("debugRuntimeClasspath", "releaseRuntimeClasspath")
        val rows = variants.flatMap { variant ->
            configurations.getByName(variant).incoming.resolutionResult.allComponents
                .mapNotNull { it.id as? ModuleComponentIdentifier }
                .map { module ->
                    check(forbiddenGroups.none { module.group == it || module.group.startsWith("$it.") }) {
                        "Prohibited dependency in $variant: ${module.displayName}"
                    }
                    "$variant\t${module.group}\t${module.module}\t${module.version}"
                }
        }.distinct().sorted()

        val report = inventory.get().asFile
        report.parentFile.mkdirs()
        report.writeText("configuration\tgroup\tartifact\tversion\n" + rows.joinToString("\n") + "\n")
        logger.lifecycle("Checked ${rows.size} runtime dependency entries across debug and release.")
    }
}
