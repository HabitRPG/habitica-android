package com.habitrpg.buildlogic.plugin

import com.android.build.api.artifact.ScopedArtifact
import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.HasDeviceTests
import com.android.build.api.variant.ScopedArtifacts
import org.gradle.api.Project
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.testing.Test
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import org.gradle.testing.jacoco.tasks.JacocoReport
import javax.inject.Inject

private const val COVERAGE_PACKAGE_INCLUDE = "com/habitrpg/**"

private val COVERAGE_GENERATED_CODE_EXCLUDES =
    listOf(
        "**/databinding/**",
        "**/Dagger*.class",
        "**/Dagger*\$*.class",
        "**/Hilt_*.class",
        "**/Hilt_*\$*.class",
        "**/*_HiltComponents*.class",
        "**/*_HiltModules*.class",
        "**/*_Factory.class",
        "**/*_Factory\$*.class",
        "**/*_MembersInjector.class",
        "**/*_MembersInjector\$*.class",
        "**/*_GeneratedInjector.class",
        "**/*_ComponentTreeDeps.class",
        "**/*Directions.class",
        "**/*Directions\$*.class",
        "**/*Args.class",
        "**/*Args\$*.class",
        // Generated PaintCode drawing code and a static emoji table: huge, and they distort the totals
        "**/HabiticaIcons.class",
        "**/HabiticaIcons\$*.class",
        "**/EmojiMap.class",
        "**/EmojiMap\$*.class",
    )

abstract class HabiticaJacocoReport : JacocoReport() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classesJars: ListProperty<RegularFile>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classesDirectories: ListProperty<Directory>

    @get:Inject
    abstract val archiveOperations: ArchiveOperations

    @get:Inject
    abstract val objects: ObjectFactory
}

internal fun Project.registerJacocoUnitTestCoverageReports() {
    pluginManager.apply("jacoco")

    tasks.withType(Test::class.java).configureEach {
        extensions.findByType(JacocoTaskExtension::class.java)?.apply {
            isIncludeNoLocationClasses = true
            excludes = listOf("jdk.internal.*")
        }
    }

    val androidComponents = extensions.findByType(AndroidComponentsExtension::class.java) ?: return
    androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) { variant ->
        val variantName = variant.name
        val capitalizedVariantName = variantName.replaceFirstChar { it.uppercase() }

        val reportTasks =
            mutableListOf(
                registerScopedJacocoReport(
                    "jacoco${capitalizedVariantName}UnitTestReport",
                    "Generates a JaCoCo unit test coverage report for the $variantName variant, scoped to com.habitrpg code.",
                    "test${capitalizedVariantName}UnitTest",
                    "outputs/unit_test_code_coverage/${variantName}UnitTest",
                    "*.exec",
                ),
            )
        // AGP's createXAndroidTestCoverageReport ignores the jar the Realm/ASM class transforms produce and reports nothing.
        if ((variant as? HasDeviceTests)?.deviceTests?.isNotEmpty() == true) {
            reportTasks +=
                registerScopedJacocoReport(
                    "jacoco${capitalizedVariantName}AndroidTestReport",
                    "Generates a JaCoCo instrumented test coverage report for the $variantName variant, scoped to com.habitrpg code.",
                    "connected${capitalizedVariantName}AndroidTest",
                    "outputs/code_coverage/${variantName}AndroidTest/connected",
                    "**/*.ec",
                )
        }

        reportTasks.forEach { reportTask ->
            variant.artifacts
                .forScope(ScopedArtifacts.Scope.PROJECT)
                .use(reportTask)
                .toGet(ScopedArtifact.CLASSES, HabiticaJacocoReport::classesJars, HabiticaJacocoReport::classesDirectories)
        }
    }
}

private fun Project.registerScopedJacocoReport(
    name: String,
    taskDescription: String,
    testTask: String,
    executionDataDir: String,
    executionDataPattern: String,
): TaskProvider<HabiticaJacocoReport> =
    tasks.register(name, HabiticaJacocoReport::class.java) {
        group = "Reporting"
        description = taskDescription
        dependsOn(testTask)

        sourceDirectories.setFrom(files("src/main/java"))
        executionData.setFrom(
            fileTree(layout.buildDirectory.dir(executionDataDir)) {
                include(executionDataPattern)
            },
        )

        // Lambdas below must not capture the Project, or the configuration cache fails to serialize them.
        val archives = archiveOperations
        val fileTrees = objects
        classDirectories.setFrom(
            classesJars.map { jars ->
                jars.map {
                    archives.zipTree(it).matching {
                        include(COVERAGE_PACKAGE_INCLUDE)
                        exclude(COVERAGE_GENERATED_CODE_EXCLUDES)
                    }
                }
            },
            classesDirectories.map { dirs ->
                dirs.map {
                    fileTrees.fileTree().from(it).matching {
                        include(COVERAGE_PACKAGE_INCLUDE)
                        exclude(COVERAGE_GENERATED_CODE_EXCLUDES)
                    }
                }
            },
        )

        reports {
            html.required.set(true)
            xml.required.set(true)
        }
    }
