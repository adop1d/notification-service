plugins {
    application
    id("io.github.gradle-nexus-plugin.publish") version "1.0.0" apply false
}

group = "com.notifications"
version = "1.0.0-SNAPSHOT"

java {
    sourceCompatibility = JavaLanguageVersion.of(21)
    targetCompatibility = JavaLanguageVersion.of(21)
}

application {
    mainClass.set("com.notifications.MainVerticle")
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("io.vertx:vertx-core:4.5.11")
    implementation("io.vertx:vertx-web:4.5.11")
    implementation("io.vertx:vertx-web-templating-handlebars:4.5.11")
    implementation("io.vertx:vertx-web-client:4.5.11")
    implementation("io.vertx:vertx-circuit-breaker:4.5.11")

    implementation("io.temporal:temporal-sdk:1.37.0")
    implementation("io.temporal:temporal-spring:1.37.0")

    implementation("org.postgresql:postgresql:42.7.3")
    implementation("io.lettuce.core:lettuce-core:6.5.2")

    implementation("io.opentelemetry:opentelemetry-api:1.38.0")
    implementation("io.opentelemetry:opentelemetry-sdk:1.38.0")
    implementation("io.opentelemetry:opentelemetry-exporter-otlp:1.38.0")

    implementation("com.fasterxml.jackson.core:jackson-databind:2.17.2")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.3")
    testImplementation("io.vertx:vertx-web-unit:4.5.11")
    testImplementation("io.vertx:vertx-junit5:4.5.11")
}

tasks.test {
    useJUnitPlatform()
}
