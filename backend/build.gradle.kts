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
    implementation(kotlin("reflect"))
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    useJUnit()
}
