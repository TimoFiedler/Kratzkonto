import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    testImplementation("junit:junit:4.13.2")
}

/**
 * Holt den Kern von Version 1.0.0 aus dem Git-Tag und legt ihn als Paket "alt" neben die Tests.
 * So reden im Abgleich-Test wirklich beide Versionen miteinander.
 */
val alterKern by tasks.registering {
    val ziel = layout.buildDirectory.dir("alt")
    val wurzel = projectDir
    outputs.dir(ziel)
    doLast {
        fun git(vararg a: String): String {
            val p = ProcessBuilder("git", *a).directory(wurzel).redirectError(ProcessBuilder.Redirect.INHERIT).start()
            val text = p.inputStream.readBytes().decodeToString()
            check(p.waitFor() == 0) { "Tag v1.0.0 fehlt. Erst: git fetch origin tag v1.0.0" }
            return text
        }
        val ordner = ziel.get().asFile.apply { deleteRecursively(); mkdirs() }
        git("ls-tree", "-r", "--name-only", "--full-tree", "v1.0.0", "kern/src/main/kotlin").lines().filter { it.endsWith(".kt") }.forEach {
            ordner.resolve(it.substringAfterLast('/'))
                .writeText(git("show", "v1.0.0:$it").replace("package de.timofiedler.kratzkonto.kern", "package de.timofiedler.kratzkonto.alt"))
        }
    }
}
kotlin.sourceSets["test"].kotlin.srcDir(alterKern)

tasks.test {
    inputs.property("ntfy", System.getenv("NTFY_URL") ?: "")
    testLogging { events("passed", "failed", "skipped"); showStackTraces = true }
}
