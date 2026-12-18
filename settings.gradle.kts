@file:Suppress("UnstableApiUsage")

import org.ajoberstar.reckon.gradle.ReckonExtension

pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.ajoberstar.reckon.settings") version "2.0.0"
}

configure<ReckonExtension> {
    setDefaultInferredScope("patch")
    stages("rc", "final")
    setScopeCalc(calcScopeFromProp().or(calcScopeFromCommitMessages()))
    setStageCalc(calcStageFromProp())
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        maven { url = uri("https://jaspersoft.jfrog.io/jaspersoft/third-party-ce-artifacts") }
    }
}

gradle.beforeProject {
    if (path !in setOf(scipamatoCore("persistence-jooq"), scipamatoPublic("persistence-jooq"))) return@beforeProject
    buildscript {
        dependencies {
            constraints {
                classpath("tools.jackson.core:jackson-core") {
                    version{ strictly("3.1.9") }
                    because(
                        "PINNED - com.optravis.jooq.gradle:jooq-gradle 3.1.4 - tools.jackson.core:... 3.1.5 -> 3.1.7"
                    )
                }
            }
        }
    }
}

rootProject.name = "scipamato"

val commonProjects = listOf(
    "utils", "entity", "persistence-api", "persistence-jooq", "wicket"
)
val coreProjects = listOf(
    "entity", "logic", "pubmed-api", "persistence-api", "persistence-jooq", "sync", "web"
)
val publicProjects = listOf("entity", "persistence-api", "persistence-jooq", "web")

fun scipamatoCommonProjects(modules: List<String>) = modules.map { "common-$it" }
fun scipamatoCoreProjects(modules: List<String>) = modules.map { "core-$it" }
fun scipamatoPublicProjects(modules: List<String>) = modules.map { "public-$it" }

fun scipamatoCommon(module: String) = "common".scipamatoModule(module)
fun scipamatoCore(module: String) = "core".scipamatoModule(module)
fun scipamatoPublic(module: String) = "public".scipamatoModule(module)

fun String.scipamatoModule(module: String) = ":$this-$module"

include(scipamatoCommonProjects(commonProjects))
include(scipamatoCoreProjects(coreProjects))
include(scipamatoPublicProjects(publicProjects))

includeBuild("gradle-plugins")

defineProjectPaths()

fun defineProjectPaths() {
    mapOf(
        "common" to commonProjects,
        "core" to coreProjects,
        "public" to publicProjects
    ).forEach { (subDir, projects) ->
        projects.forEach { projectName ->
            project(subDir.getPath(projectName)).projectDir = file("$subDir/$subDir-$projectName")
        }
    }
}

fun String.getPath(project: String): String = when (this) {
    "common" -> scipamatoCommon(project)
    "core" -> scipamatoCore(project)
    "public" -> scipamatoPublic(project)
    else -> throw IllegalArgumentException("project $project is not handled...")
}
