dependencies {
    implementation(project(":server"))

    testImplementation(rootProject.libs.bundles.junit)
    testRuntimeOnly(rootProject.libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

tasks.register<JavaExec>("dumpBdsLoginData") {
    group = "allay"
    description = "Connects to a local offline BDS and dumps login-time vanilla protocol data."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("org.allaymc.data.dumper.BdsLoginDataDumper")
    workingDir = rootProject.projectDir
}

tasks.register<JavaExec>("generateProtocolMappings") {
    group = "allay"
    description = "Generates cross-version block and item downgrade mapping resources from BedrockData and StateUpdater."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("org.allaymc.data.CrossVersionMappingGenerator")
    workingDir = rootProject.projectDir
}
