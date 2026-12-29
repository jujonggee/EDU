plugins {
    java
    id("org.springframework.boot") version "3.5.14"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "kr.edu"
version = "0.1.0"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
        vendor = JvmVendorSpec.BELLSOFT
    }
}

repositories { mavenCentral() }

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
    implementation("org.springframework.boot:spring-boot-starter-security")
    runtimeOnly("com.webauthn4j:webauthn4j-core:0.29.7.RELEASE")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.flywaydb:flyway-core")
    runtimeOnly("org.flywaydb:flyway-mysql")
    runtimeOnly("org.mariadb.jdbc:mariadb-java-client")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }
tasks.test { useJUnitPlatform() }

val windowsPowerShell = providers.environmentVariable("SystemRoot").map {
    "$it/System32/WindowsPowerShell/v1.0/powershell.exe"
}
val databaseConfig = layout.projectDirectory.file("config/database.properties")
val localAiModel = layout.projectDirectory.file("data/local-ai/model-name.txt")
val startLocalAi = layout.projectDirectory.file("config/start-local-ai.ps1")
val execOperations = objects.newInstance(LocalBootRun::class.java).execOperations

tasks.bootRun {
    doFirst {
        if (windowsPowerShell.isPresent && localAiModel.asFile.isFile && !environment.containsKey("EDU_LOCAL_AI_MODEL")) {
            val model = localAiModel.asFile.readText().trim()
            if (model.isNotEmpty()) {
                val port = environment["EDU_LOCAL_AI_PORT"]?.toString()?.toIntOrNull() ?: 11434
                val startup = execOperations.exec {
                    commandLine(windowsPowerShell.get(), "-NoProfile", "-NonInteractive", "-ExecutionPolicy",
                        "RemoteSigned", "-File", startLocalAi.asFile.absolutePath, "-Port", port.toString())
                    isIgnoreExitValue = true
                }
                if (startup.exitValue != 0) logger.warn("Local AI did not start. Existing lessons will still open.")
                environment("EDU_LOCAL_AI_MODEL", model)
            }
        }
        val explicitSpringSettings = listOf(
            "EDU_DB_URL", "SPRING_DATASOURCE_URL", "SPRING_PROFILES_ACTIVE", "SPRING_PROFILES_DEFAULT",
            "SPRING_APPLICATION_JSON", "SPRING_CONFIG_NAME", "SPRING_CONFIG_LOCATION", "SPRING_CONFIG_ADDITIONAL_LOCATION"
        )
        val explicitProperty = Regex("^(--|-D)?(spring\\.|EDU_DB_URL)")
        val configured = explicitSpringSettings.any { !environment[it]?.toString().isNullOrBlank() } ||
            (args.orEmpty() + jvmArgs.orEmpty() + systemProperties.keys).any { explicitProperty.containsMatchIn(it) }
        if (!configured && databaseConfig.asFile.isFile) {
            environment("SPRING_PROFILES_ACTIVE", "database-local")
        }
    }
}

val deploymentEnabled = layout.projectDirectory.file("data/deploy/my-edu.enabled")
val deploymentScript = layout.projectDirectory.file("config/deploy-edu.ps1")
val deploymentJar = tasks.bootJar.flatMap { it.archiveFile }
val deploymentJava = javaToolchains.launcherFor(java.toolchain)

tasks.build {
    doLast {
        if (deploymentEnabled.asFile.isFile) {
            execOperations.exec {
                commandLine(windowsPowerShell.get(), "-NoProfile", "-NonInteractive", "-ExecutionPolicy",
                    "RemoteSigned", "-File", deploymentScript.asFile.absolutePath,
                    "-JarPath", deploymentJar.get().asFile.absolutePath,
                    "-JavaPath", deploymentJava.get().executablePath.asFile.absolutePath)
            }
        }
    }
}

abstract class LocalBootRun @javax.inject.Inject constructor(
    val execOperations: org.gradle.process.ExecOperations
)
