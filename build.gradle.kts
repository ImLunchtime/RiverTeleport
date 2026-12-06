plugins {
    id("java-library")
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    // SQLite JDBC driver, bundled into the final plugin jar (fat jar) below.
    implementation("org.xerial:sqlite-jdbc:3.53.2.1")
    // Floodgate API + GeyserMC Cumulus forms, provided at runtime by the Floodgate
    // plugin (see softdepend in plugin.yml). Compile-only — never bundled.
    // Prefer libs/ (stable, independent of the runtime plugins folder); fall back
    // to the local dev server's plugins folder.
    compileOnly(files(
        if (file("libs/floodgate-spigot.jar").exists()) "libs/floodgate-spigot.jar"
        else "run/plugins/floodgate-spigot.jar"
    ))
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

// Produce a self-contained plugin jar: merge the (runtime) SQLite driver into it.
tasks.jar {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    val excludes = listOf(
        "META-INF/INDEX.LIST",
        "META-INF/MANIFEST.MF",
        "META-INF/*.SF",
        "META-INF/*.DSA",
        "META-INF/*.RSA",
        "module-info.class",
        "META-INF/versions/*/module-info.class",
    )
    // Unpack every runtime dependency (only sqlite-jdbc) into the plugin jar.
    val runtime: FileCollection = configurations.runtimeClasspath.get()
    for (file in runtime) {
        from(zipTree(file)) {
            exclude(excludes)
        }
    }
}

tasks {
    runServer {
        // Configure the Minecraft version for our task.
        // This is the only required configuration besides applying the plugin.
        // Your plugin's jar (or shadowJar if present) will be used automatically.
        minecraftVersion("1.21.11")
        jvmArgs("-Xms2G", "-Xmx2G", "-Dcom.mojang.eula.agree=true", "-Dfile.encoding=UTF-8")
    }

    processResources {
        val props = mapOf("version" to version)
        filesMatching("plugin.yml") {
            expand(props)
        }
    }
}
