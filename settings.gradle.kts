// Say It In English — Stonecutter çoklu yükleyici / çoklu sürüm iskeleti (mc-baslat şablonu).
// Her "düğüm" (node) = bir MC sürümü + bir yükleyici = bir jar.
// Düğümün derleme betiği, yükleyiciye ve sürüm hattına göre seçilir:
//   build.fabric.gradle.kts        -> Fabric Loom (remap YOK; 26.x obfuscation'sız MC)
//   build.fabric-remap.gradle.kts  -> Fabric Loom remap (1.x; Mojang eşlemeleri)
//   build.neoforge.gradle.kts      -> NeoForge ModDevGradle
//   build.forge.gradle.kts         -> ForgeGradle 7 (26.x Forge)
//   build.legacyforge.gradle.kts   -> ModDevGradle legacyforge (Forge 1.20.1)
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/") { name = "Fabric" }
        maven("https://maven.neoforged.net/releases/") { name = "NeoForged" }
        maven("https://maven.minecraftforge.net/") { name = "MinecraftForge" }
        maven("https://maven.kikugie.dev/releases") { name = "KikuGie Releases" }
        maven("https://maven.kikugie.dev/snapshots") { name = "KikuGie Snapshots" }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("dev.kikugie.stonecutter") version "0.9.8"
}

stonecutter {
    create(rootProject) {
        fun node(mc: String, loader: String, script: String = loader) {
            version("$mc-$loader", mc).buildscript = "build.$script.gradle.kts"
        }
        node("26.4", "fabric")
        node("26.3", "fabric")
        node("26.2", "fabric")
        node("26.1.2", "fabric")
        node("1.21.11", "fabric", "fabric-remap")
        node("1.21.10", "fabric", "fabric-remap")
        node("1.20.1", "fabric", "fabric-remap")
        node("26.4", "neoforge")
        node("26.3", "neoforge")
        node("1.21.1", "neoforge")
        node("26.4", "forge")
        node("26.3", "forge")
        node("1.20.1", "forge", "legacyforge")

        // Depodaki (git) kaynak kodu bu düğümün durumunda tutulur.
        vcsVersion = "26.3-fabric"
    }
}

rootProject.name = "sayitenglish"
