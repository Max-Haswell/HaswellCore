import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.bundling.Zip
import org.gradle.api.tasks.Exec
import org.gradle.api.publish.maven.MavenPublication
import io.github.haswellcore.forgegradle.tasks.DelayedJar
import org.gradle.api.artifacts.ModuleVersionIdentifier
import java.io.ByteArrayOutputStream
// Imported, not referenced as java.security.*: in a build script `java` resolves to the
// java-library project extension, and `java.security.MessageDigest` fails to compile.
import java.security.MessageDigest

plugins {
    base
    id("maven-publish")
    id("java-library")
    id("haswellcore") // Assuming this is a custom plugin still available
}

repositories {
    maven {
        name = "juanmuscaria"
        url = uri("https://github.com/juanmuscaria/maven/raw/master")
    }
    maven {
        name = "thermos"
        url = uri("https://github.com/juanmuscaria/maven/raw/master/ThermosLibs")
    }
    maven {
        name = "forge"
        url = uri("https://maven.minecraftforge.net/")
    }
    maven {
        name = "minecraft"
        url = uri("https://libraries.minecraft.net/")
    }
    maven {
        name = "gtnh"
        url = uri("https://nexus.gtnewhorizons.com/repository/public/")
    }
    // Last-resort fallback: the GTNH nexus proxies central for most artifacts, but the
    // SLF4J binding below must resolve even if a proxy cache is stale.
    mavenCentral()
}

configure<io.github.haswellcore.forgegradle.DevExtension> {
    version = "1.7.10"
    mcpVersion = "9.08"
    mainClass = "cpw.mods.fml.relauncher.ServerLaunchWrapper"
    tweakClass = "cpw.mods.fml.common.launcher.FMLTweaker"
    installerVersion = "1.4"

    // Repos used on the generated subprojects
    repos = listOf("https://github.com/juanmuscaria/maven/raw/master/ThermosLibs",
        "https://github.com/juanmuscaria/maven/raw/master",
        "https://maven.minecraftforge.net/",
        "https://oss.sonatype.org/content/repositories/snapshots/",
        "https://nexus.gtnewhorizons.com/repository/public/",
        "https://libraries.minecraft.net/")
}

extensions.configure<ExtraPropertiesExtension>("ext") {
    set("mcVersion", "1.7.10")
    set("forgeVersion", "1614")
    set("revision", "1.0.7")
}

group = "io.github.haswellcore"

// Last-resort version for builds with no git metadata at all (no branch, no tag).
val haswellCoreVersion = "5.4"
// GitHub release tags use vN. Keep the lowercase implementation-version label
// (haswellcore-vN) embedded in the jar so its banner and metadata remain compatible.
val releaseTag: String? = (findProperty("haswellcoreReleaseTag") as String?)?.trim()?.takeIf { it.isNotEmpty() }
    ?: try {
        runGit("tag", "--points-at", "HEAD", "--list", "v[0-9]*")
            .lineSequence()
            .firstOrNull { it.matches(Regex("v[0-9]+")) }
            ?.let { "haswellcore-$it" }
    } catch (e: Exception) {
        null
    }

version = releaseTag?.let { "${extra["mcVersion"]}-$it" }
    ?: if (gitInfo("branch") != "master") {
        // Sanitize the branch: a '/' in it would leak into the jar path as a nested directory.
        "${extra["mcVersion"]}-${gitInfo("branch").replace('/', '-')}-${gitInfo("hash")}"
    } else {
        "${extra["mcVersion"]}-$haswellCoreVersion"
    }

val libraries by configurations.creating {
    isCanBeConsumed = false; isCanBeResolved = true;
}

// Libraries kept out of the jar's Class-Path, mapped to the lowest Java major that can load them.
// A jar the running JVM cannot read is not inert on the Class-Path, and the JVM reads that line
// before any of our code runs, so the only way to keep it away from an old JVM is to never name it
// there; DeferredLibraries attaches these at runtime once the Java version is known.
val deferredLibraries = mapOf("org.openjdk.nashorn:nashorn-core" to 11)

configurations["implementation"].extendsFrom(libraries)

dependencies {
    // Compile-only: the SLF4J 1.6-1.8 binding in src/main/java/org/slf4j/impl must compile
    // against the real API, but at runtime slf4j-api itself comes from ServerWrapper's
    // class path - bundling our own copy would risk two API versions in one JVM.
    compileOnly("org.slf4j:slf4j-api:1.7.36")

    "libraries"("com.gtnewhorizons.retrofuturabootstrap:RetroFuturaBootstrap:1.1.0") {
        exclude(group = "org.apache.logging.log4j")
    }
    "libraries"("com.google.code.gson:gson:2.14.0")
    "libraries"("org.apache.commons:commons-lang3:3.17.0")
    "libraries"("org.apache.commons:commons-compress:1.27.1")
    "libraries"("org.ow2.asm:asm:9.9.1")
    "libraries"("org.ow2.asm:asm-commons:9.9.1")
    "libraries"("org.ow2.asm:asm-tree:9.9.1")
    "libraries"("org.ow2.asm:asm-analysis:9.9.1")
    "libraries"("org.ow2.asm:asm-util:9.9.1")
    "libraries"("org.ow2.asm:asm-deprecated:7.1")
    "libraries"("jakarta.xml.bind:jakarta.xml.bind-api:3.0.1")
    "libraries"("com.sun.xml.bind:jaxb-impl:3.0.2")
    "libraries"("org.openjdk.nashorn:nashorn-core:15.4")
    "libraries"("it.unimi.dsi:fastutil:8.5.18")

    // Forge 1.7.10 declares these server-required runtime libraries in jsons/1.7.10-rel.json.
    // Third-party mods can load them during preInit even though HaswellCore has no direct source
    // references; include Forge's Typesafe Config and Akka artifacts (OpenComputers needs Config).
    // Keep the Scala runtime pinned to Forge's 2.11.1 line (the missing Seq in crash reports is
    // supplied by scala-library).
    "libraries"("com.typesafe.akka:akka-actor_2.11:2.3.3")
    "libraries"("com.typesafe:config:1.2.1")
    "libraries"("org.scala-lang:scala-actors-migration_2.11:1.1.0")
    "libraries"("org.scala-lang:scala-compiler:2.11.1")
    "libraries"("org.scala-lang.plugins:scala-continuations-library_2.11:1.0.2")
    "libraries"("org.scala-lang.plugins:scala-continuations-plugin_2.11.1:1.0.2")
    "libraries"("org.scala-lang:scala-library:2.11.1")
    "libraries"("org.scala-lang:scala-parser-combinators_2.11:1.0.1")
    "libraries"("org.scala-lang:scala-reflect:2.11.1")
    "libraries"("org.scala-lang:scala-swing_2.11:1.0.1")
    "libraries"("org.scala-lang:scala-xml_2.11:1.0.2")

    // Other libs
    "libraries"("commons-io:commons-io:2.18.0")
    "libraries"("io.github.cruciblemc:launchwrapper:1.13@jar")
    "libraries"("net.sf.jopt-simple:jopt-simple:5.0.1")
    "libraries"("lzma:lzma:0.0.1")
    "libraries"("org.yaml:snakeyaml:1.9")
    "libraries"("commons-lang:commons-lang:2.6")
    "libraries"("org.avaje:ebean:2.7.3")
    "libraries"("jline:jline:2.6")
    "libraries"("net.md-5:SpecialSource:1.10.0")
    "libraries"("net.sourceforge.argo:argo:2.25")
    "libraries"("com.googlecode.json-simple:json-simple:1.1")
    "libraries"("org.xerial:sqlite-jdbc:3.7.2")
    "libraries"("mysql:mysql-connector-java:5.1.14")
    "libraries"("javax.persistence:persistence-api:1.0.2")
    "libraries"("pw.prok:KImagine:0.2.0@jar")
    "libraries"("org.apache.httpcomponents:httpclient:4.4.1")
    "libraries"("net.openhft:affinity:3.0.1")
    // Coloured console output: log4j2's ConsoleAppender picks this up on Windows and
    // switches the console into virtual-terminal mode so the ANSI codes in log4j2.xml
    // actually render instead of showing up as escape garbage. 1.18 (not the old 1.11)
    // because Windows 10/11 console VT support landed after 1.11.
    "libraries"("org.fusesource.jansi:jansi:1.18")
    "libraries"("com.koloboke:koloboke-impl-jdk8:1.0.0")
    "libraries"("java3d:vecmath:1.3.1")
    "libraries"("net.minecraft:server:1.7.10")
}

// Keep the checked-in config reference in sync with the annotated source of truth and its RU catalog.
val configReferenceScript = file("scripts/generate_config_reference.py")
val configSource = file("src/main/java/io/github/haswellcore/HaswellCoreConfigs.java")
val configCommentCatalog = file("src/main/resources/assets/haswellcore/lang/comments.properties")
val configReference = file("docs/config-reference.md")
val pythonCommand = if (System.getProperty("os.name").toLowerCase().contains("windows")) {
    listOf("py", "-3")
} else {
    listOf("python3")
}
val configReferenceArguments = listOf(
    configReferenceScript.absolutePath,
    "--source", configSource.absolutePath,
    "--catalog", configCommentCatalog.absolutePath,
    "--output", configReference.absolutePath
)

tasks.register<Exec>("generateConfigReference") {
    group = "documentation"
    description = "Generates docs/config-reference.md from HaswellCore config annotations and translations."
    workingDir(projectDir)
    commandLine(*(pythonCommand + configReferenceArguments).toTypedArray())
    inputs.files(configReferenceScript, configSource, configCommentCatalog)
    outputs.file(configReference)
    outputs.upToDateWhen { false }
}

tasks.register<Exec>("checkConfigReference") {
    group = "verification"
    description = "Checks that docs/config-reference.md matches the config source and translations."
    workingDir(projectDir)
    commandLine(*(pythonCommand + configReferenceArguments + "--check").toTypedArray())
    inputs.files(configReferenceScript, configSource, configCommentCatalog, configReference)
}

tasks.register<Jar>("packageJavadoc") {
    dependsOn(":eclipse:cauldron:javadoc")
    archiveClassifier.set("javadoc")
    destinationDirectory.set(layout.buildDirectory.dir("libs"))
}

tasks.named<Jar>("jar").configure {
    manifest {
        attributes(
            mapOf(
                "Thermos-Git-Branch" to gitInfo("branch"),
                "Thermos-Git-Hash" to gitInfo("fullHash"),
                "Thermos-Group" to project.group,
                "Thermos-Channel" to project.name,
                "Thermos-Version" to project.version,
                "Thermos-Legacy" to true,
                // HaswellCore identity mirrors of the legacy Thermos-* attributes: new code
                // should read these; the Thermos-* names stay for mods/plugins that still
                // probe them, so nothing that relies on the old identity breaks.
                "HaswellCore-Git-Branch" to gitInfo("branch"),
                "HaswellCore-Git-Hash" to gitInfo("fullHash"),
                "HaswellCore-Group" to project.group,
                "HaswellCore-Channel" to project.name,
                "HaswellCore-Version" to project.version,
                "Implementation-Vendor" to "CrucibleMC Team",
                "Implementation-Title" to project.name,
                "Implementation-Version" to project.version,
                "Specification-Vendor" to "Bukkit Team",
                "Specification-Title" to "Bukkit",
                "Specification-Version" to "1.7.10-R0.1-SNAPSHOT",
                "Forge-Version" to "10.13.4.1614",
                "TweakClass" to "cpw.mods.fml.common.launcher.FMLTweaker",
                "Main-Class" to "cpw.mods.fml.relauncher.ServerLaunchWrapper",
                "Class-Path" to generateClasspath(),
                "HaswellCore-Libs" to generateMavenLibs(),
                "HaswellCore-Deferred-Libs" to generateDeferredLibs()
            )
        )
    }
}

tasks.named<DelayedJar>("packageServer").configure {
    doFirst {
        manifest {
            attributes(
                mapOf(
                    "Thermos-Git-Branch" to gitInfo("branch"),
                    "Thermos-Git-Hash" to gitInfo("fullHash"),
                    "Thermos-Group" to project.group,
                    "Thermos-Channel" to project.name,
                    "Thermos-Version" to project.version,
                    "Thermos-Legacy" to true,
                    // HaswellCore identity mirrors - see the jar task for rationale.
                    "HaswellCore-Git-Branch" to gitInfo("branch"),
                    "HaswellCore-Git-Hash" to gitInfo("fullHash"),
                    "HaswellCore-Group" to project.group,
                    "HaswellCore-Channel" to project.name,
                    "HaswellCore-Version" to project.version,
                    "Implementation-Vendor" to "CrucibleMC Team",
                    "Implementation-Title" to project.name,
                    "Implementation-Version" to project.version,
                    "Specification-Vendor" to "Bukkit Team",
                    "Specification-Title" to "Bukkit",
                    "Specification-Version" to "1.7.10-R0.1-SNAPSHOT",
                    "Forge-Version" to "10.13.4.1614",
                    "TweakClass" to "cpw.mods.fml.common.launcher.FMLTweaker",
                    "Main-Class" to "cpw.mods.fml.relauncher.ServerLaunchWrapper",
                    "Class-Path" to generateClasspath(),
                    "HaswellCore-Libs" to generateMavenLibs(),
                    "HaswellCore-Deferred-Libs" to generateDeferredLibs()
                )
            )
        }
    }
}

tasks.register<Zip>("packageLibraries") {
    archiveFileName.set("libraries.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))

    outputs.upToDateWhen { false }

    // cleanPackages wipes build/distributions; without this dependency Gradle is free to run
    // the two in either order, and the zip can end up deleted right after it was written.
    dependsOn("cleanPackages")

    // Laid out exactly like generateClasspath(), because that is what reads it back: the server
    // jar's own Class-Path resolves every library at
    // libraries/<group as path>/<name>/<version>/<name>-<version>.jar, relative to the server
    // directory. A flat archive resolves none of them, so the offline case this task exists to
    // cover ends with the server on an empty classpath, dying on the first class a library owns.
    // `ServerWrapper installAuthlib` patches AuthLib inside the upstream server library jar.
    // Use the maintainer-provided patched artifact in the release archive so the Gravit session
    // bridge survives a clean library extraction; verify its tracked sidecar before packaging.
    val libraryArtifacts = configurations["libraries"].resolvedConfiguration.resolvedArtifacts
    val patchedServerJar = project.file("build-support/gravit-authlib/server-1.7.10.jar")
    val patchedServerMd5 = project.file("build-support/gravit-authlib/server-1.7.10.jar.md5")
    inputs.files(patchedServerJar, patchedServerMd5)

    libraryArtifacts.forEach { art ->
        val id = art.moduleVersion.id
        val isPatchedServer =
            id.group == "net.minecraft" && id.name == "server" && id.version == "1.7.10"
        val source = if (isPatchedServer) patchedServerJar else art.file
        from(source) {
            into("libraries/${id.group.replace('.', '/')}/${id.name}/${id.version}")
            // A published file name can carry a classifier; the Class-Path entry never does.
            rename { "${id.name}-${id.version}.jar" }
        }
    }

    // MD5 sidecars: the bootstrap requires a matching <jar>.md5 and fails fast when either
    // file is absent or a strict checksum does not match. Include the lowercase-hex checksum
    // beside every JAR so the extracted archive passes the same runtime validation offline.
    val checksumRoot = layout.buildDirectory.dir("tmp/packageLibrariesChecksums")
    doFirst {
        if (!patchedServerJar.isFile || !patchedServerMd5.isFile) {
            throw GradleException(
                "Missing GravitLauncher-patched server library or its MD5 sidecar in build-support/gravit-authlib"
            )
        }
        val recordedPatchedMd5 = patchedServerMd5.readText().trim()
        val digest = MessageDigest.getInstance("MD5")
        var patchedServerFound = false
        libraryArtifacts.forEach { art ->
            val id = art.moduleVersion.id
            val isPatchedServer =
                id.group == "net.minecraft" && id.name == "server" && id.version == "1.7.10"
            val source = if (isPatchedServer) patchedServerJar else art.file
            // toList() first: joinToString is an Iterable extension, ByteArray has none.
            val hash = digest.digest(source.readBytes()).toList().joinToString("") { "%02x".format(it) }
            if (isPatchedServer) {
                patchedServerFound = true
                if (!hash.equals(recordedPatchedMd5, ignoreCase = true)) {
                    throw GradleException(
                        "The GravitLauncher server JAR MD5 does not match its tracked sidecar: " +
                            "expected $recordedPatchedMd5, got $hash"
                    )
                }
            }
            val target = checksumRoot.get()
                .dir("libraries/${id.group.replace('.', '/')}/${id.name}/${id.version}")
                .file("${id.name}-${id.version}.jar.md5")
                .asFile
            target.parentFile.mkdirs()
            target.writeText(hash)
        }
        if (!patchedServerFound) {
            throw GradleException(
                "The libraries configuration did not resolve net.minecraft:server:1.7.10; " +
                    "cannot package the GravitLauncher AuthLib patch"
            )
        }
    }
    from(checksumRoot)

    group = "haswellcore"
    description = "Package all necessary libraries and checksums for an offline HaswellCore installation"
}

// buildPackages is the documented distribution entry point; include the required offline
// libraries archive there too, rather than relying on callers to remember a separate task.
tasks.named("buildPackages").configure {
    dependsOn("packageLibraries")
}

// The public libraries ZIP contains GravitLauncher AuthLib, so standalone-server smoke tests
// need the upstream server library as a test-only baseline. This copy is never a release asset.
tasks.register("exportVanillaServerLibraryForCiSmoke") {
    val vanillaServer = configurations["libraries"].resolvedConfiguration.resolvedArtifacts
        .singleOrNull { art ->
            val id = art.moduleVersion.id
            id.group == "net.minecraft" && id.name == "server" && id.version == "1.7.10"
        }?.file
        ?: throw GradleException(
            "Cannot find the upstream net.minecraft:server:1.7.10 library for CI smoke tests"
        )
    val destination = layout.buildDirectory.file("tmp/ci-smoke/vanilla-server-1.7.10.jar")
    inputs.file(vanillaServer)
    outputs.file(destination)
    doLast {
        val target = destination.get().asFile
        target.parentFile.mkdirs()
        vanillaServer.copyTo(target, overwrite = true)
    }
    group = "verification"
    description = "Export the unpatched Minecraft server library for standalone CI smoke tests"
}

publishing {
    publications {
        create<MavenPublication>("haswellcore") {
            artifact(tasks.named("packageApi"))
            artifact(tasks.named("packageJavadoc"))
        }
    }
    repositories {
        maven {
            name = "filesystem"
            url = uri("${buildDir}/repo")
        }
    }
}

// Git helper
fun gitInfo(key: String): String {
    val cache = project.extra.properties.getOrPut("gitInfoCached") {
        if (file(".git").exists()) {
            mapOf(
                "hash" to runGit("log", "--format=%h", "-n", "1"),
                "fullHash" to runGit("log", "--format=%H", "-n", "1"),
                "branch" to runGit("rev-parse", "--abbrev-ref", "HEAD"),
                "message" to runGit("log", "--format=%B", "-n", "1")
            )
        } else {
            mapOf(
                "hash" to "NOT_A_GIT",
                "fullHash" to "NOT_A_GIT",
                "branch" to "NOT_A_GIT",
                "message" to "NOT_A_GIT"
            )
        }
    } as Map<*, *>
    return cache[key] as String
}

fun runGit(vararg args: String): String {
    val stdout = ByteArrayOutputStream()
    project.exec {
        commandLine("git", *args)
        standardOutput = stdout
    }
    return stdout.toString().trim()
}

fun isDeferred(id: ModuleVersionIdentifier): Boolean =
    deferredLibraries.containsKey("${id.group}:${id.name}")

fun generateClasspath(): String =
    configurations["libraries"].resolvedConfiguration.resolvedArtifacts
        .filterNot { isDeferred(it.moduleVersion.id) }
        .joinToString(" ") { art ->
            val id = art.moduleVersion.id
            "libraries/${id.group.replace('.', '/')}/${id.name}/${id.version}/${id.name}-${id.version}.jar"
        }

fun generateMavenLibs(): String =
    configurations["libraries"].resolvedConfiguration.resolvedArtifacts.joinToString(" ") { art ->
        val id = art.moduleVersion.id
        "${id.group}:${id.name}:${id.version}"
    }

// Deferred libraries are packaged and validated like the rest, only the Class-Path skips them -
// unless the running JVM is too old to load them at all, in which case HaswellCoreMetadata leaves them
// out of its validation list. The archive still contains them for a later JVM that can attach them.
fun generateDeferredLibs(): String =
    configurations["libraries"].resolvedConfiguration.resolvedArtifacts
        .filter { isDeferred(it.moduleVersion.id) }
        .joinToString(" ") { art ->
            val id = art.moduleVersion.id
            "${id.group}:${id.name}:${id.version}:${deferredLibraries["${id.group}:${id.name}"]}"
        }