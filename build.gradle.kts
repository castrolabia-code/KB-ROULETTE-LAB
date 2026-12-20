import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.roborazzi) apply false
}

allprojects {
    group = "com.castrolabs.kbrl"
    version = "0.1.0"
}

val coreModules = setOf(
    "core-math", "core-roulette", "core-statistics", "core-simulation",
    "core-strategies", "core-data", "core-import-export",
)

subprojects {
    if (name in coreModules) {
        apply(plugin = "org.jetbrains.kotlin.jvm")

        // Bytecode 17: compatible con D8/R8 de Android y con Compose Desktop.
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }

        extensions.configure<KotlinJvmProjectExtension> {
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_17)
                allWarningsAsErrors.set(true)
                freeCompilerArgs.add("-Xjsr305=strict")
            }
            explicitApi()
        }

        dependencies {
            "testImplementation"(kotlin("test"))
            "testImplementation"(platform(rootProject.libs.junit.bom))
            "testImplementation"(rootProject.libs.junit.jupiter)
            "testRuntimeOnly"(rootProject.libs.junit.launcher)
        }

        tasks.withType<Test>().configureEach {
            useJUnitPlatform()
            maxHeapSize = "1g"
            testLogging {
                events("failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }
}
