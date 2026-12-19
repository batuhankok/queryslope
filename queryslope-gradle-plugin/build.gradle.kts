import org.gradle.plugin.compatibility.compatibility

plugins {
    id("com.gradle.plugin-publish") version "2.2.1"
}

group = "me.batuhan.queryslope"
description = "Shows, compares and checks QuerySlope reports in Gradle builds."

// The Maven build defines the version of all artifacts.
version = providers.fileContents(layout.projectDirectory.file("../pom.xml")).asText.map { pom ->
    val parent = Regex("<artifactId>queryslope-parent</artifactId>\\s*<version>([^<]+)</version>")
    requireNotNull(parent.find(pom)) { "../pom.xml does not define a version" }.groupValues[1]
}.get()

// The Maven build deploys its artifacts here, see CONTRIBUTING.md.
val mavenArtifacts = providers.gradleProperty("queryslope.repository")
    .orElse(layout.projectDirectory.dir("../target/repository").asFile.path)
val testRepository = layout.buildDirectory.dir("repository")

repositories {
    exclusiveContent {
        forRepository {
            maven {
                name = "queryslope"
                url = uri(mavenArtifacts)
            }
        }
        filter { includeGroup("me.batuhan.queryslope") }
    }
    mavenCentral()
}

dependencies {
    implementation("me.batuhan.queryslope:queryslope-server:$version")

    testImplementation(platform("org.junit:junit-bom:5.14.1"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core:3.27.6")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

configurations.configureEach {
    // The artifacts of the Maven build change without a new version during development.
    resolutionStrategy.cacheChangingModulesFor(0, "seconds")
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 17
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-serial,-classfile", "-Werror"))
}

tasks.jar {
    from("../LICENSE") { into("META-INF") }
}

tasks.javadoc {
    (options as StandardJavadocDocletOptions).addBooleanOption("Xdoclint:all,-missing", true)
    (options as StandardJavadocDocletOptions).addBooleanOption("Werror", true)
}

gradlePlugin {
    website = "https://github.com/batuhankok/queryslope"
    vcsUrl = "https://github.com/batuhankok/queryslope.git"
    plugins {
        create("queryslope") {
            id = "me.batuhan.queryslope"
            implementationClass = "me.batuhan.queryslope.gradle.QuerySlopePlugin"
            displayName = "QuerySlope"
            description = project.description
            tags = listOf("sql", "testing", "performance", "jdbc", "hibernate")
            compatibility {
                features {
                    configurationCache = true
                }
            }
        }
    }
}

publishing {
    publications.withType<MavenPublication>().configureEach {
        pom {
            name = "QuerySlope Gradle Plugin"
            description = project.description
            url = "https://github.com/batuhankok/queryslope"
            licenses {
                license {
                    name = "Apache-2.0"
                    url = "https://www.apache.org/licenses/LICENSE-2.0.txt"
                }
            }
            developers {
                developer {
                    name = "Batuhan Kök"
                    email = "hello@batuhan.me"
                    url = "https://batuhan.me"
                }
            }
            scm {
                connection = "scm:git:https://github.com/batuhankok/queryslope.git"
                url = "https://github.com/batuhankok/queryslope"
            }
        }
    }
    repositories {
        maven {
            name = "test"
            url = uri(testRepository)
        }
    }
}

tasks.test {
    useJUnitPlatform()
    // The consumers of the tests resolve the plugin through its marker, like a published release.
    dependsOn("publishAllPublicationsToTestRepository")
    inputs.dir(testRepository).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("queryslope.version", version.toString())
    systemProperty("queryslope.repositories.plugin", testRepository.get().asFile.path)
    systemProperty("queryslope.repositories.modules", uri(mavenArtifacts).path)
    systemProperty("java.io.tmpdir", temporaryDir.path)
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
