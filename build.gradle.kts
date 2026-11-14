import buildlogic.GenerateJpaPersistenceDescriptor

plugins {
    application
    alias(libs.plugins.spotless)
}

group = "ca.ucalgary.ensf614"
version = "0.1.0"

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

val generatedJpaResources = layout.buildDirectory.dir("generated/resources/jpa")

sourceSets {
    main {
        java.setSrcDirs(listOf("src"))
        resources.setSrcDirs(listOf("resources"))
        resources.srcDir(generatedJpaResources)
        resources.exclude("META-INF/persistence.xml.template")
    }
    test {
        java.setSrcDirs(listOf("tests"))
        resources.setSrcDirs(listOf("tests/resources"))
    }
}

dependencies {
    implementation(libs.flatlaf)
    implementation(libs.sqlite.jdbc)
    implementation(libs.flyway.core)
    implementation(platform(libs.hibernate.platform))
    implementation(libs.hibernate.core)
    implementation(libs.hibernate.community.dialects)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

application {
    mainClass = "presentation.FlightReservationApplication"
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 21
}

tasks.test {
    useJUnitPlatform()
}

spotless {
    java {
        target("src/**/*.java", "tests/**/*.java")
        googleJavaFormat("1.36.1")
    }
}

tasks.named("check") {
    dependsOn(tasks.named("spotlessCheck"))
}

dependencyLocking {
    lockAllConfigurations()
}

val generateJpaPersistenceDescriptor = tasks.register<GenerateJpaPersistenceDescriptor>("generateJpaPersistenceDescriptor") {
    group = "build"
    description = "Generates the JPA managed-class list from compiled persistence annotations."

    classesDirectory.set(layout.buildDirectory.dir("classes/java/main"))
    annotationClasspath.from(configurations.compileClasspath)
    descriptorTemplate.set(layout.projectDirectory.file("resources/META-INF/persistence.xml.template"))
    generatedDescriptor.set(generatedJpaResources.map { it.file("META-INF/persistence.xml") })

    dependsOn(tasks.named("compileJava"))
}

tasks.named("processResources") {
    dependsOn(generateJpaPersistenceDescriptor)
}

tasks.register<Zip>("sourceZip") {
    group = "distribution"
    description = "Packages project Java sources and runtime resources for submission."
    archiveBaseName = "flight-reservation-sources"
    eachFile {
        if (name == "gradlew") {
            permissions {
                user { execute = true }
                group { execute = true }
                other { execute = true }
            }
        }
    }

    from("src") {
        include("**/*.java")
        into("src")
    }
    from("tests") {
        include("**/*.java")
        into("tests")
    }
    from("tests/resources") {
        into("tests/resources")
    }
    from("resources") {
        into("resources")
    }
    from("docs") {
        exclude("**/.DS_Store")
        into("docs")
    }
    from("buildSrc") {
        include("build.gradle.kts", "src/**")
        into("buildSrc")
    }
    from(
        "README.md",
        "CONTRIBUTING.md",
        ".gitattributes",
        ".editorconfig",
        ".gitignore",
        "settings.gradle.kts",
        "build.gradle.kts",
        "gradle.lockfile",
        "settings-gradle.lockfile",
        "gradlew",
        "gradlew.bat"
    )
    from("gradle/libs.versions.toml") {
        into("gradle")
    }
    from("gradle/wrapper/gradle-wrapper.jar") {
        into("gradle/wrapper")
    }
    from("gradle/wrapper/gradle-wrapper.properties") {
        into("gradle/wrapper")
    }
}
