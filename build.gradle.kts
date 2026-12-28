import java.io.ByteArrayOutputStream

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
    developmentOnly("com.h2database:h2")
    testRuntimeOnly("com.h2database:h2")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }
tasks.test { useJUnitPlatform() }

val windowsPowerShell = providers.environmentVariable("SystemRoot").map {
    "$it/System32/WindowsPowerShell/v1.0/powershell.exe"
}
val localKeysScript = layout.projectDirectory.file("config/local-keys.ps1")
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
        if (configured) return@doFirst
        if (databaseConfig.asFile.isFile) {
            environment("SPRING_PROFILES_ACTIVE", "database-local")
            return@doFirst
        }
        if (!windowsPowerShell.isPresent) return@doFirst

        val keyNames = listOf("EDU_SECURITY_DATA_KEY", "EDU_SECURITY_LOOKUP_KEY")
        val supplied = keyNames.count { !environment[it]?.toString().isNullOrBlank() }
        if (supplied == 0) {
            val output = ByteArrayOutputStream()
            execOperations.exec {
                commandLine(windowsPowerShell.get(), "-NoProfile", "-NonInteractive",
                    "-ExecutionPolicy", "RemoteSigned", "-File", localKeysScript.asFile.absolutePath)
                standardOutput = output
            }
            val keys = output.toString(Charsets.US_ASCII).lineSequence().filter { it.isNotBlank() }.toList()
            if (keys.size != keyNames.size || keys.any { !it.matches(Regex("[A-Za-z0-9+/]{43}=")) }) {
                throw GradleException("Unable to load the two local database keys.")
            }
            environment(keyNames.zip(keys).toMap())
        } else if (supplied != keyNames.size) {
            throw GradleException("Set both EDU_SECURITY_DATA_KEY and EDU_SECURITY_LOOKUP_KEY, or leave both unset.")
        }
        environment("SPRING_PROFILES_ACTIVE", "local")
    }
}

abstract class LocalBootRun @javax.inject.Inject constructor(
    val execOperations: org.gradle.process.ExecOperations
)
