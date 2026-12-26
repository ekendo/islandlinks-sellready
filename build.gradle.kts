import org.gradle.api.artifacts.dsl.LockMode
import org.gradle.api.tasks.bundling.AbstractArchiveTask

buildscript {
    configurations.classpath {
        resolutionStrategy.eachDependency {
            if (requested.group == "io.netty" && requested.version?.startsWith("4.1.") == true) {
                useVersion("4.1.137.Final")
                because("Keep tooling Netty modules aligned on the patched 4.1 release")
            }
            if (requested.group == "org.bouncycastle" &&
                requested.name in setOf("bcprov-jdk18on", "bcpkix-jdk18on", "bcutil-jdk18on")) {
                useVersion("1.85")
                because("Keep Android build tooling on the patched Bouncy Castle provider")
            }
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

subprojects {
    configurations.matching { it.name.startsWith("_internal-unified-test-platform") }.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "io.netty" && requested.version?.startsWith("4.1.") == true) {
                useVersion("4.1.137.Final")
                because("Keep tooling Netty modules aligned on the patched 4.1 release")
            }
        }
    }

    dependencyLocking {
        lockAllConfigurations()
        lockMode.set(LockMode.STRICT)
    }

    tasks.withType<AbstractArchiveTask>().configureEach {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }
}
