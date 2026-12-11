/*
 * Copyright (C) 2016-2026 phantombot.github.io/PhantomBot
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

import java.io.ByteArrayOutputStream
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import org.gradle.process.ExecOperations

plugins {
    java
}

/*
 * Build options, given as -P<name>=<value>:
 * - version: the release version, default custom
 * - buildtype: such as nightly_build or stable, default custom
 * - fallback.revision: the git SHA to use when it can not be read from git, default unknown
 * - isdocker, isstresstest: set to any value to turn on
 */
if (version == Project.DEFAULT_VERSION) {
    version = "custom"
}
val pbVersion = version.toString()
val buildType = providers.gradleProperty("buildtype").map { it.trim() }.filter { it.isNotEmpty() }.orElse("custom")
val isDocker = providers.gradleProperty("isdocker").isPresent
val isStressTest = providers.gradleProperty("isstresstest").isPresent

/**
 * The short git SHA of HEAD, or nothing if there is no .git folder or git can not be run
 */
abstract class GitRevision : ValueSource<String, GitRevision.Params> {
    interface Params : ValueSourceParameters {
        val projectDir: DirectoryProperty
    }

    @get:Inject
    abstract val execOperations: ExecOperations

    override fun obtain(): String? {
        val dir = parameters.projectDir.get().asFile
        if (!dir.resolve(".git").isDirectory) {
            return null
        }

        return try {
            val out = ByteArrayOutputStream()
            execOperations.exec {
                workingDir = dir
                commandLine("git", "rev-parse", "--short", "HEAD")
                standardOutput = out
                errorOutput = ByteArrayOutputStream()
                isIgnoreExitValue = true
            }
            out.toString().trim().ifEmpty { null }
        } catch (e: Exception) {
            null
        }
    }
}

val repoVersion = providers.of(GitRevision::class) {
    parameters.projectDir.set(layout.projectDirectory)
}.orElse(providers.gradleProperty("fallback.revision")).orElse("unknown")

repositories {
    mavenCentral()
}

dependencies {
    // Spring. Only the Spring, Reactor and Netty BOMs from Spring Boot 4.1.3 are used, so the versions of the other dependencies stay as they are below.
    // Spring Boot 4.1 is the newest line on Reactor 2025.0, which Discord4J 3.3 is built on
    implementation(platform("org.springframework:spring-framework-bom:7.0.11"))
    implementation(platform("io.projectreactor:reactor-bom:2025.0.9"))
    implementation(platform("io.netty:netty-bom:4.2.20.Final"))
    implementation(platform("org.springframework.security:spring-security-bom:7.1.3"))
    implementation("org.springframework.boot:spring-boot-starter:4.1.3")
    // Web server: Spring WebFlux on Reactor Netty, with Spring Security
    implementation("org.springframework:spring-webflux")
    implementation("org.springframework.security:spring-security-config")
    implementation("org.springframework.security:spring-security-web")
    // General
    implementation("com.discord4j:discord4j-core:3.3.3")
    constraints {
        // Discord4J 3.3.3 brings Caffeine 2.9.3, which uses sun.misc.Unsafe; Java 25 warns about that, and a later Java
        // refuses it
        implementation("com.github.ben-manes.caffeine:caffeine:3.3.1")
    }
    implementation("net.engio:mbassador:1.3.2")
    implementation("com.vdurmont:emoji-java:5.1.1")
    // Networking
    implementation("io.netty:netty-codec-http")
    implementation("io.netty:netty-transport-native-epoll")
    implementation("io.netty:netty-transport-native-kqueue")
    implementation("io.projectreactor.netty:reactor-netty")
    // Database. HikariCP is the version Spring Boot 4.1.3 uses
    implementation("com.zaxxer:HikariCP:7.0.2")
    implementation("org.springframework:spring-jdbc")
    implementation("org.springframework:spring-tx")
    implementation("com.h2database:h2:2.5.252")
    implementation("org.jooq:jooq:3.21.9")
    implementation("org.springframework.boot:spring-boot-jooq:4.1.3")
    implementation("org.mariadb.jdbc:mariadb-java-client:3.5.11")
    implementation("com.mysql:mysql-connector-j:26.10.0")
    implementation("org.xerial:sqlite-jdbc:3.54.1.0")
    // Utility
    implementation("commons-codec:commons-codec:1.23.0")
    implementation("commons-io:commons-io:2.22.0")
    implementation("org.apache.commons:commons-text:1.15.0")
    implementation("org.json:json:20260814")
    implementation("org.mozilla:rhino:1.9.2")
    implementation("org.mozilla:rhino-tools:1.9.2")
    implementation("org.slf4j:slf4j-api:2.0.20")

    testImplementation("org.springframework.boot:spring-boot-starter-test:4.1.3")
    testImplementation("io.projectreactor:reactor-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The bot logs through tv.phantombot.console, so Spring Boot's Logback setup is left out
configurations.all {
    exclude(group = "org.springframework.boot", module = "spring-boot-starter-logging")
}

// Older H2 versions, loaded from lib.extra/ to upgrade old databases. One configuration each, since Gradle keeps only the newest version of a module
val libExtra = listOf("com.h2database:h2:2.1.214", "com.h2database:h2:1.4.200").map {
    configurations.detachedConfiguration(dependencies.create(it))
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

// RepoVersion.java is filled in from src/main/templates at build time
val generateRepoVersion = tasks.register<Copy>("generateRepoVersion") {
    inputs.property("version", pbVersion)
    inputs.property("repoVersion", repoVersion)
    inputs.property("buildType", buildType)
    inputs.property("isDocker", isDocker)
    inputs.property("isStressTest", isStressTest)
    from("src/main/templates")
    into(layout.buildDirectory.dir("generated/sources/repoVersion"))
    filter { line: String ->
        line.replace("@phantombot.version@", pbVersion)
            .replace("@repository.version@", repoVersion.get())
            .replace("@buildtype@", buildType.get())
            .replace("@isdocker@", isDocker.toString())
            .replace("@isstresstest@", isStressTest.toString())
    }
}

sourceSets.main {
    java.srcDir(generateRepoVersion)
}

// Integration tests start the built bot in temporary folders and talk to its web server, websockets and datastores
val integrationTestSourceSet = sourceSets.create("integrationTest")
configurations["integrationTestImplementation"].extendsFrom(configurations.testImplementation.get())
configurations["integrationTestRuntimeOnly"].extendsFrom(configurations.testRuntimeOnly.get())
// The simulated passkey authenticator is shared with the unit tests
dependencies {
    "integrationTestImplementation"(sourceSets.test.get().output)
}

tasks.compileJava {
    options.encoding = "UTF-8"
    // -parameters keeps the parameter names, which Spring uses to choose between beans of the same type, such as the two
    // CaselessProperties
    options.compilerArgs.addAll(listOf("-parameters", "-Xlint:unchecked", "-Xlint:-options", "-XDenableSunApiLintControl",
            "--add-exports", "java.base/sun.security.x509=ALL-UNNAMED"))
}

tasks.compileTestJava {
    options.encoding = "UTF-8"
}

// The settings the unit tests and the database tests share
fun Test.unitTestSettings() {
    // As in java.opt: the AutoSSL certificate code and the native libraries of SQLite and Netty
    jvmArgs("--add-exports", "java.base/sun.security.x509=ALL-UNNAMED", "--enable-native-access=ALL-UNNAMED")
    // Mockito loads its agent when the JVM starts, as Java 25 asks agents to be loaded. An agent turns class data sharing off
    // for the other classes, so it is off here to spare the warning
    jvmArgs("-Xshare:off")
    val mockitoAgent = configurations.testRuntimeClasspath
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-javaagent:" + mockitoAgent.get().files.first { it.name.startsWith("mockito-core-") }.absolutePath)
    })
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.test {
    // The tests tagged database run in databaseTest
    useJUnitPlatform { excludeTags("database") }
    // The tests run in their own folder, since the bot's console writes logs/ there. The contract tests find javascript-source/ and
    // src/main/java/ through phantombot.project
    val testRunDir = layout.buildDirectory.dir("test-run").get().asFile
    workingDir = testRunDir
    systemProperty("phantombot.project", projectDir.absolutePath)
    // The contract tests read the scripts, so a change to a script alone runs them again
    inputs.dir("javascript-source")
    inputs.dir("development-resources/javascript-source")
    // ScriptApiDocTest checks the tables of the Script API page; with -Pupdate.docs it writes them instead
    inputs.file("docs/guides/content/developerdocs/scriptapi.md")
    inputs.file("docs/guides/content/developerdocs/scriptmigration.md")
    if (project.hasProperty("update.docs")) {
        systemProperty("phantombot.updateDocs", "true")
        outputs.upToDateWhen { false }
    }
    doFirst { testRunDir.mkdirs() }
    unitTestSettings()
}

// The database tests load a real H2 or SQLite datastore in config/ of their folder. The records and tables of the bot find
// the datastore through static fields, so each test class runs in a JVM of its own
val databaseTest = tasks.register<Test>("databaseTest") {
    group = "verification"
    description = "Loads the H2 and SQLite datastores in a temporary folder and checks the key-value store and the panel user writes."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("database") }
    forkEvery = 1L
    val databaseTestRunDir = layout.buildDirectory.dir("database-test-run").get().asFile
    workingDir = databaseTestRunDir
    doFirst { databaseTestRunDir.mkdirs() }
    unitTestSettings()
    shouldRunAfter(tasks.test)
}

tasks.named<JavaCompile>("compileIntegrationTestJava") {
    options.encoding = "UTF-8"
}

// The built bot, for the bots that the integration tests and the class list start: PhantomBot.jar, and the libraries its
// Class-Path names, which go in lib/ next to it
val botJar = tasks.jar.flatMap { it.archiveFile }
val botLibraries = configurations.runtimeClasspath
val botFiles = CommandLineArgumentProvider {
    listOf("-Dphantombot.jar=" + botJar.get().asFile.absolutePath,
        "-Dphantombot.lib=" + botLibraries.get().files.joinToString(File.pathSeparator) { it.absolutePath },
        "-Dphantombot.libextra=" + libExtra.flatMap { it.files }.joinToString(File.pathSeparator) { it.absolutePath })
}

val integrationTest = tasks.register<Test>("integrationTest") {
    group = "verification"
    description = "Starts the built bot in temporary folders and checks its web server, websockets and datastores."
    testClassesDirs = integrationTestSourceSet.output.classesDirs
    classpath = integrationTestSourceSet.runtimeClasspath
    useJUnitPlatform()
    // The bot folders are built from resources/ and javascript-source/ in the project folder
    workingDir = projectDir
    inputs.file(botJar)
    inputs.files(botLibraries)
    inputs.files(libExtra)
    inputs.dir("resources/web")
    inputs.dir("resources/config")
    inputs.dir("javascript-source")
    jvmArgumentProviders.add(botFiles)
    // The tests set the Host header and connect to the bot's own self-signed certificate on 127.0.0.1
    systemProperty("jdk.httpclient.allowRestrictedHeaders", "host")
    systemProperty("jdk.internal.httpclient.disableHostnameVerification", "true")
    shouldRunAfter(tasks.test)
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.check {
    dependsOn(databaseTest, integrationTest)
}

// The classes the bot loads while it starts, recorded from a training start of the built bot. The bot turns the list into a
// class data sharing archive, which makes the next start faster
val classList = tasks.register<JavaExec>("classList") {
    group = "build"
    description = "Records the classes the bot loads while it starts, for the class data sharing archive."
    classpath = integrationTestSourceSet.runtimeClasspath
    mainClass.set("tv.phantombot.integration.ClassListRecorder")
    // The bot folder is built from resources/ and javascript-source/ in the project folder
    workingDir = projectDir
    val output = layout.buildDirectory.file("classlist/PhantomBot.classlist")
    inputs.file(botJar)
    inputs.files(botLibraries)
    inputs.dir("resources/web")
    inputs.dir("resources/config")
    inputs.dir("javascript-source")
    inputs.file("resources/java.opt")
    outputs.file(output)
    jvmArgumentProviders.add(botFiles)
    argumentProviders.add(CommandLineArgumentProvider { listOf(output.get().asFile.absolutePath) })
}

// PhantomBot.jar holds the bot's own classes; the libraries are in lib/, named in its Class-Path
tasks.jar {
    archiveFileName.set("PhantomBot.jar")
    val classPath = configurations.runtimeClasspath.map { c -> c.files.joinToString(" ") { "lib/" + it.name } }
    manifest {
        attributes(
            "Bundle-Name" to "PhantomBot",
            "Bundle-Version" to pbVersion,
            "Bundle-Revision" to repoVersion,
            "Bundle-Date" to DateTimeFormatter.ofPattern("MMM dd yyyy HH:mm:ss zzz", Locale.ENGLISH).format(ZonedDateTime.now(ZoneId.of("GMT"))),
            "Implementation-Title" to "PhantomBot",
            "Implementation-Version" to pbVersion,
            "Implementation-Revision" to repoVersion,
            "Implementation-URL" to "https://phantombot.github.io/PhantomBot",
            "Class-Path" to classPath,
            "Main-Class" to "tv.phantombot.PhantomBot"
        )
    }
}

// The bot as it is run: dist/PhantomBot-<version>/. Files already in the folder, such as a bot's config and database, are kept
val distDir = layout.projectDirectory.dir("dist/PhantomBot-$pbVersion")
val dist = tasks.register<Copy>("dist") {
    group = "distribution"
    description = "Builds the dist/PhantomBot-<version> folder."
    // The folder may hold a bot's config and database, which Gradle should not take a snapshot of
    doNotTrackState("The dist folder may hold a running bot's data")
    into(distDir)
    from(tasks.jar)
    from(classList)
    into("lib") {
        from(configurations.runtimeClasspath)
    }
    into("lib.extra") {
        from(libExtra)
    }
    from("resources")
    into("scripts") {
        from("javascript-source")
    }
}

tasks.register<Zip>("distZip") {
    group = "distribution"
    description = "Zips the dist/PhantomBot-<version> folder."
    dependsOn(dist)
    destinationDirectory.set(layout.projectDirectory.dir("dist"))
    archiveFileName.set("PhantomBot-$pbVersion.zip")
    from(distDir) {
        into("PhantomBot-$pbVersion")
    }
}

// Downloads every dependency; the Dockerfile runs it first to keep them in their own layer
tasks.register("resolveDependencies") {
    // The integration test classes too, since dist runs the class list recorder from them
    inputs.files(configurations.compileClasspath, configurations.runtimeClasspath, libExtra,
        configurations["integrationTestCompileClasspath"], configurations["integrationTestRuntimeClasspath"])
    doLast {
    }
}

tasks.javadoc {
    destinationDirectory.set(layout.projectDirectory.dir("dist/javadoc"))
    isFailOnError = false
    (options as StandardJavadocDocletOptions).apply {
        encoding = "UTF-8"
        docEncoding = "utf8"
        charSet = "utf8"
        source = "25"
        author(true)
        windowTitle = "PhantomBot JavaDoc"
        docTitle = "<h1>PhantomBot</h1>"
        header = "<a id=\"javadoc-stable\" href=\"/javadoc-stable/index.html\">Stable</a>&nbsp;|&nbsp;<a id=\"javadoc-nightly\" href=\"/javadoc/index.html\">Nightly</a>" +
            "<script>document.getElementById('javadoc-' + (window.location.pathname.includes('javadoc-stable') ? 'stable' : 'nightly')).style.fontWeight = 'bold';</script>"
        bottom = "<i>Copyright &copy; 2016-2026 phantombot.github.io/PhantomBot</i>"
        stylesheetFile = file("development-resources/javadoc-theme.css")
        addBooleanOption("-allow-script-in-comments", true)
        links(
            "https://docs.oracle.com/en/java/javase/25/docs/api/",
            "https://javadoc.io/doc/com.discord4j/discord4j-common/latest/",
            "https://javadoc.io/doc/com.discord4j/discord4j-core/latest/",
            "https://javadoc.io/doc/com.discord4j/discord4j-rest/latest/",
            "https://stleary.github.io/JSON-java/",
            "https://netty.io/4.1/api/",
            "https://projectreactor.io/docs/core/release/api/",
            "https://projectreactor.io/docs/netty/release/api/",
            "https://www.jooq.org/javadoc/latest/"
        )
    }
}
