// Fabric — 26.x (obfuscation'sız Minecraft): Loom remap YOK, mod bağımlılıkları düz implementation.
plugins {
    id("net.fabricmc.fabric-loom")
}

repositories {
    // Mod Menu (Fabric, isteğe bağlı ayar ekranı). Yeni bağımlılıkların maven'ları buraya.
    maven("https://maven.terraformersmc.com/releases/") { name = "TerraformersMC" }
    // Modrinth maven: maven.modrinth:<proje>:<sürüm-kimliği>
    exclusiveContent {
        forRepository { maven("https://api.modrinth.com/maven") { name = "Modrinth" } }
        filter { includeGroup("maven.modrinth") }
    }
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:${property("deps.minecraft")}")
    implementation("net.fabricmc:fabric-loader:${property("deps.fabric_loader")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("deps.fabric_api")}")
    compileOnly(property("deps.modmenu").toString())
}

// Test oyunu hep aynı oyuncu adıyla açılsın (dünya verisi aynı oyuncuya bağlı kalır).
loom {
    runs {
        named("client") { programArgs("--username", "SpicesFire") }
    }
}

extra["releaseJar"] = "jar"
apply(from = rootProject.file("gradle/common.gradle.kts"))
