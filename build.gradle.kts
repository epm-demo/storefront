import org.openapitools.generator.gradle.plugin.tasks.GenerateTask

plugins {
    java
    jacoco
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
    id("org.openapi.generator") version "7.28.0"
    id("com.google.cloud.tools.jib") version "3.5.5"
    id("com.diffplug.spotless") version "8.12.0"
}

group = "com.platform"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencyManagement {
    imports {
        mavenBom("io.awspring.cloud:spring-cloud-aws-dependencies:4.3.0-M1")
        mavenBom("software.amazon.awssdk:bom:2.60.0")
    }
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-opentelemetry")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("io.awspring.cloud:spring-cloud-aws-starter-sqs")
    implementation("io.awspring.cloud:spring-cloud-aws-starter-sns")
    implementation("io.awspring.cloud:spring-cloud-aws-starter-dynamodb")
    implementation("io.opentelemetry.instrumentation:opentelemetry-aws-sdk-2.2:2.34.0-alpha")
    implementation("software.amazon.awssdk:cognitoidentityprovider")
    implementation("software.amazon.awssdk:apache5-client")
    implementation("software.amazon.awssdk:netty-nio-client")
    implementation("com.github.ben-manes.caffeine:caffeine")
    implementation("com.anthropic:anthropic-java:3.21.0")
    implementation("io.github.resilience4j:resilience4j-circuitbreaker:2.4.0")
    implementation("io.github.resilience4j:resilience4j-retry:2.4.0")
    implementation("io.github.resilience4j:resilience4j-bulkhead:2.4.0")
    implementation("com.github.f4b6a3:uuid-creator:6.1.1")
    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("io.micrometer:micrometer-tracing-bridge-otel")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val openApiOutputDir = layout.buildDirectory.dir("generated/openapi")

tasks.named<GenerateTask>("openApiGenerate") {
    generatorName = "spring"
    inputSpec = layout.projectDirectory.file("src/main/resources/openapi.yaml")
    outputDir = openApiOutputDir
    apiPackage = "com.platform.storefront.api"
    modelPackage = "com.platform.storefront.dto"
    modelNameSuffix = "Dto"
    typeMappings = mapOf("DateTime" to "Instant")
    importMappings = mapOf("Instant" to "java.time.Instant")
    configOptions = mapOf(
        "interfaceOnly" to "true",
        "skipDefaultInterface" to "true",
        "useSpringBoot4" to "true",
        "useSpringBoot3" to "false",
        "useJackson3" to "true",
        "useTags" to "true",
        "useBeanValidation" to "true",
        "openApiNullable" to "false",
        "documentationProvider" to "none",
        "annotationLibrary" to "none",
        "hideGenerationTimestamp" to "true",
        "configPackage" to "com.platform.storefront.api.configuration",
        "sourceFolder" to "src/main/java",
    )
}

sourceSets {
    main {
        java {
            srcDir(openApiOutputDir.map { it.dir("src/main/java") })
        }
    }
}

tasks.compileJava {
    dependsOn(tasks.named("openApiGenerate"))
}

jib {
    from {
        image = "eclipse-temurin:21-jdk"
    }
    to {
        image = "storefront"
    }
}

testing {
    suites {
        named<JvmTestSuite>("test") {
            useJUnitJupiter()
            targets {
                all {
                    testTask.configure {
                        useJUnitPlatform { excludeTags("live") }
                    }
                }
            }
        }

        register<JvmTestSuite>("integrationTest") {
            useJUnitJupiter()
            dependencies {
                implementation(project())
                implementation("org.springframework.boot:spring-boot-starter-test")
                implementation("org.springframework.boot:spring-boot-starter-webmvc-test")
                implementation("org.springframework.security:spring-security-test")
                implementation("org.testcontainers:testcontainers")
                implementation("org.awaitility:awaitility")
                implementation("org.springframework.boot:spring-boot-micrometer-tracing-test")
            }
            targets {
                all {
                    testTask.configure {
                        useJUnitPlatform { excludeTags("live") }
                        shouldRunAfter(tasks.test)
                    }
                }
            }
        }
    }
}

tasks.register<Test>("liveTest") {
    description = "Runs tests tagged 'live' against external services."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("live") }
    testLogging.showStandardStreams = true
}

configurations {
    named("integrationTestImplementation") {
        extendsFrom(configurations.implementation.get())
    }
    named("integrationTestRuntimeOnly") {
        extendsFrom(configurations.runtimeOnly.get())
    }
}

tasks.named("check") {
    dependsOn(testing.suites.named("integrationTest"))
}

spotless {
    java {
        target("src/**/*.java")
        eclipse().configFile("config/eclipse-formatter.xml")
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
}

jacoco {
    toolVersion = "0.8.14"
}

val coverageExcludes = listOf(
    "com/platform/storefront/api/*",
    "com/platform/storefront/api/configuration/**",
    "com/platform/storefront/dto/**",
    "com/platform/storefront/StorefrontApplication*",
    "com/platform/storefront/config/**/*Properties*",
    "com/platform/storefront/config/ai/ClaudeClientConfig*",
)

val coverageClasses = files(sourceSets.main.map { main -> main.output.classesDirs.map { fileTree(it) { exclude(coverageExcludes) } } })
    .builtBy(tasks.classes)
val coverageExecutionData = fileTree(layout.buildDirectory.dir("jacoco")) { include("test.exec", "integrationTest.exec") }

val checkCoverageInputs by tasks.registering {
    dependsOn(tasks.classes)
    mustRunAfter(tasks.test, tasks.named("integrationTest"))
    doLast {
        check(!coverageClasses.isEmpty) { "No compiled classes to measure coverage for" }
        check(coverageExecutionData.files.any { it.length() > 0 }) {
            "No JaCoCo execution data (test.exec, integrationTest.exec) found in build/jacoco"
        }
    }
}

tasks.jacocoTestReport {
    dependsOn(checkCoverageInputs)
    classDirectories.setFrom(coverageClasses)
    executionData.setFrom(coverageExecutionData)
    mustRunAfter(tasks.test, tasks.named("integrationTest"))
    reports {
        xml.required = true
        html.required = true
    }
}

tasks.jacocoTestCoverageVerification {
    dependsOn(checkCoverageInputs)
    classDirectories.setFrom(coverageClasses)
    executionData.setFrom(coverageExecutionData)
    mustRunAfter(tasks.test, tasks.named("integrationTest"))
    violationRules {
        rule {
            limit {
                counter = "LINE"
                minimum = "0.95".toBigDecimal()
            }
            limit {
                counter = "BRANCH"
                minimum = "0.90".toBigDecimal()
            }
        }
    }
}

tasks.named("check") {
    dependsOn(tasks.jacocoTestReport, tasks.jacocoTestCoverageVerification)
}
