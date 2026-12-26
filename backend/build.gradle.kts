plugins {
    kotlin("jvm") version "2.3.21"
    id("org.springframework.boot") version "4.1.1"
}

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:4.1.1"))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.security:spring-security-oauth2-resource-server")
    implementation("com.google.firebase:firebase-admin:9.12.0") {
        exclude(group = "com.google.cloud", module = "google-cloud-firestore")
        exclude(group = "com.google.cloud", module = "google-cloud-storage")
    }
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation(kotlin("reflect"))
    implementation(platform("software.amazon.awssdk:bom:2.31.77"))
    implementation("software.amazon.awssdk:s3")
    implementation("software.amazon.awssdk:url-connection-client")
    implementation("org.apache.pdfbox:pdfbox:3.0.6")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.testcontainers:testcontainers-postgresql")
}

tasks.test {
    useJUnit()
    systemProperty("user.timezone", "UTC")
    val storageSmoke = providers.environmentVariable("CAREERSYNC_STORAGE_SMOKE").orElse("false")
    inputs.property("storageSmoke", storageSmoke)
    outputs.upToDateWhen { storageSmoke.get() != "true" }
}

tasks.processResources {
    from("../web/resume.html") { into("recruiter") }
}
