// NeoForge — ModDevGradle (26.3 ve 1.21.1; ikisi de Mojang adlarıyla, yeniden eşleme yok).
plugins {
    id("net.neoforged.moddev")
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

neoForge {
    version = property("deps.neoforge").toString()

    // Erişim dönüştürücü gerekirse (port aşaması):
    // accessTransformers.from(rootProject.file("src/main/resources/META-INF/accesstransformer.cfg"))

    runs {
        register("client") {
            client()
            gameDirectory = file("run/")
            programArguments.addAll("--username", "SpicesFire")
        }
        register("server") {
            server()
            gameDirectory = file("run/")
            programArgument("--nogui")
        }
    }

    mods {
        register(property("mod.id").toString()) {
            sourceSet(sourceSets["main"])
        }
    }
}

dependencies {
}

extra["releaseJar"] = "jar"
apply(from = rootProject.file("gradle/common.gradle.kts"))

