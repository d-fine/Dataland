// dataland-user-service

val sonarSources by extra(sourceSets.asMap.values.flatMap { sourceSet -> sourceSet.allSource })
val jacocoSources by extra(sonarSources)
val jacocoClasses by extra(
    project.files(
        sourceSets.asMap.values.flatMap { sourceSet ->
            sourceSet.output.classesDirs.map {
                fileTree(it) {
                    exclude("**/openApiClient/**")
                }
            }
        },
    ),
)
val jacocoVersion: String by project
val openApiGeneratorTimeOutThresholdInSeconds: String by project

plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
    jacoco
    id("org.springdoc.openapi-gradle-plugin")
    id("com.gorylenko.gradle-git-properties")
    id("org.springframework.boot")
    kotlin("kapt")
    id("org.jetbrains.kotlin.plugin.jpa")
    kotlin("plugin.serialization")
}
dependencies {
    implementation(project(":dataland-backend-utils"))
    implementation(project(":dataland-keycloak-adapter"))
    implementation(project(":dataland-message-queue-utils"))
    implementation(libs.moshi.kotlin)
    implementation(libs.flyway)
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.flyway.core)
    implementation(libs.jackson.kotlin)
    implementation(libs.json)
    implementation(libs.log4j.api)
    implementation(libs.log4j.to.slf4j)
    implementation(libs.logback.classic)
    implementation(libs.logback.core)
    implementation(libs.okhttp)
    implementation(libs.slf4j.api)
    implementation(libs.springdoc.openapi.ui)
    implementation(Spring.boot.actuator)
    implementation(libs.spring.boot.starter.rabbitmq)
    implementation(Spring.boot.data.jpa)
    implementation(Spring.boot.oauth2ResourceServer)
    implementation(Spring.boot.security)
    implementation(Spring.boot.validation)
    implementation(Spring.boot.web)
    implementation(libs.spring.boot.jackson2)
    runtimeOnly(libs.h2)
    runtimeOnly(libs.postgresql)
    testImplementation(libs.mockito.kotlin)
    testImplementation(Spring.boot.test)
    testImplementation(Spring.security.spring_security_test)
    testImplementation(project(":dataland-backend-utils", "testArtifacts"))
    testImplementation(libs.spring.boot.jdbc.test)
    testImplementation(libs.spring.boot.webmvc.test)
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(libs.testcontainers.postgresql)
    kapt(Spring.boot.configurationProcessor)
}

openApi {
    apiDocsUrl.set("http://localhost:8490/users/v3/api-docs")
    customBootRun {
        args.set(listOf("--spring.profiles.active=nodb", "--server.port=8490"))
    }
    outputFileName.set("$projectDir/userServiceOpenApi.json")
    waitTimeInSeconds.set(openApiGeneratorTimeOutThresholdInSeconds.toInt())
}

tasks.register("generateBackendClient", org.openapitools.generator.gradle.plugin.tasks.GenerateTask::class) {
    description = "Task to generate clients for the backend service."
    group = "clients"
    val backendClientDestinationPackage = "org.dataland.datalandbackend.openApiClient"
    inputSpec.set(project.file("${project.rootDir}/dataland-backend/backendOpenApi.json").path)
    outputDir.set(
        layout.buildDirectory
            .dir("clients/backend")
            .get()
            .toString(),
    )
    packageName.set(backendClientDestinationPackage)
    modelPackage.set("$backendClientDestinationPackage.model")
    apiPackage.set("$backendClientDestinationPackage.api")
    generatorName.set("kotlin")

    additionalProperties.set(
        mapOf(
            "removeEnumValuePrefix" to false,
        ),
    )
    configOptions.set(
        mapOf(
            "serializationLibrary" to "jackson",
            "dateLibrary" to "java21",
            "useTags" to "true",
        ),
    )
}

tasks.register("generateCommunityManagerClient", org.openapitools.generator.gradle.plugin.tasks.GenerateTask::class) {
    description = "Task to generate clients for the community manager service."
    group = "clients"
    val communityManagerClientDestinationPackage = "org.dataland.datalandcommunitymanager.openApiClient"
    inputSpec.set(project.file("${project.rootDir}/dataland-community-manager/communityManagerOpenApi.json").path)
    outputDir.set(
        layout.buildDirectory
            .dir("clients/community-manager")
            .get()
            .toString(),
    )
    packageName.set(communityManagerClientDestinationPackage)
    modelPackage.set("$communityManagerClientDestinationPackage.model")
    apiPackage.set("$communityManagerClientDestinationPackage.api")
    generatorName.set("kotlin")

    additionalProperties.set(
        mapOf(
            "removeEnumValuePrefix" to false,
        ),
    )
    configOptions.set(
        mapOf(
            "withInterfaces" to "true",
            "withSeparateModelsAndApi" to "true",
        ),
    )
}

tasks.register("generateDataSourcingServiceClient", org.openapitools.generator.gradle.plugin.tasks.GenerateTask::class) {
    description = "Task to generate clients for the data sourcing service."
    group = "clients"
    val dataSourcingServiceClientDestinationPackage = "org.dataland.dataSourcingService.openApiClient"
    inputSpec.set(project.file("${project.rootDir}/dataland-data-sourcing-service/dataSourcingServiceOpenApi.json").path)
    outputDir.set(
        layout.buildDirectory
            .dir("clients/data-sourcing-service")
            .get()
            .toString(),
    )
    packageName.set(dataSourcingServiceClientDestinationPackage)
    modelPackage.set("$dataSourcingServiceClientDestinationPackage.model")
    apiPackage.set("$dataSourcingServiceClientDestinationPackage.api")
    generatorName.set("kotlin")

    configOptions.set(
        mapOf(
            "dateLibrary" to "java21",
            "useTags" to "true",
        ),
    )
}

tasks.register("generateClients") {
    description = "Generate all required clients"
    group = "clients"
    dependsOn("generateBackendClient")
    dependsOn("generateCommunityManagerClient")
    dependsOn("generateDataSourcingServiceClient")
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
    dependsOn("generateClients")
    dependsOn(":dataland-message-queue-utils:assemble")
}

tasks.getByName("runKtlintCheckOverMainSourceSet") {
    dependsOn("generateClients")
}

tasks.getByName("ktlintMainSourceSetCheck") {
    dependsOn("generateClients")
}

tasks.getByName("runKtlintFormatOverMainSourceSet") {
    dependsOn("generateClients")
}

tasks.getByName("ktlintMainSourceSetFormat") {
    dependsOn("generateClients")
}

tasks.test {
    useJUnitPlatform()

    extensions.configure(JacocoTaskExtension::class) {
        setDestinationFile(
            layout.buildDirectory
                .dir("clients/jacoco/jacoco.exec")
                .get()
                .asFile,
        )
    }
}

jacoco {
    toolVersion = jacocoVersion
}

sourceSets {
    val main by getting
    main.kotlin.srcDir(layout.buildDirectory.dir("clients/backend/src/main/kotlin"))
    main.kotlin.srcDir(layout.buildDirectory.dir("clients/community-manager/src/main/kotlin"))
    main.kotlin.srcDir(layout.buildDirectory.dir("clients/data-sourcing-service/src/main/kotlin"))
}

ktlint {
    filter {
        exclude("**/openApiClient/**")
    }
}
