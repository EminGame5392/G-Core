// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

plugins {
    id("gmc.java8-library-conventions")
}

dependencies {
    implementation(project(":g-core-api"))
    implementation(project(":g-core-messaging-spi"))
    implementation(project(":modules:messaging"))
    implementation(libs.jedis)
}

// Ш1: доказывает, что Pub/Sub и AUTH работают без org.json, поэтому его не встраивают в JAR G-Core.
// redis-authx-core обязателен: JedisPubSubBase ссылается на redis.clients.authentication.core.Token.
val minimalJedisTest by tasks.registering(Test::class) {
    description = "Runs the Jedis transport tests without org.json."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath.filter { file ->
        !file.name.startsWith("json-")
    }
    useJUnitPlatform {
        includeTags()
    }
    filter.includeTestsMatching("*JedisTransportTest")
    systemProperty("gcore.test.minimalJedis", "true")
}

tasks.named("check") {
    dependsOn(minimalJedisTest)
}
