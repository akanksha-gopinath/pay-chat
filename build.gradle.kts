plugins {
    java
    application
}

application {
    mainClass.set("com.chat.ChatServer")
}

group = "com.chat"
version = "1.0.0"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.java-websocket:Java-WebSocket:1.5.6")
    implementation("redis.clients:jedis:5.1.0")
    implementation("software.amazon.awssdk:dynamodb:2.25.16")
    implementation("org.json:json:20240303")
    implementation("org.slf4j:slf4j-simple:2.0.12")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.named<JavaExec>("run") {
    standardInput = System.`in`
}
