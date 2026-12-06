// Fabric — 1.x (obfuscated Minecraft): Loom remap + resmi Mojang eşlemeleri, mod bağımlılıkları mod* ile.
plugins {
    id("net.fabricmc.fabric-loom-remap")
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
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:${property("deps.fabric_loader")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${property("deps.fabric_api")}")
    modCompileOnly(property("deps.modmenu").toString())
}

// Test oyunu hep aynı oyuncu adıyla açılsın (dünya verisi aynı oyuncuya bağlı kalır).
loom {
    runs {
        named("client") { programArgs("--username", "SpicesFire") }
    }
}

extra["releaseJar"] = "remapJar"
apply(from = rootProject.file("gradle/common.gradle.kts"))
