// Forge 1.20.1 — ModDevGradle "legacyforge" (SRG'ye reobf + mixin refmap; ForgeGradle 6 yerine,
// aynı Gradle 9.7.1 içinde çalışır). Mod bağımlılıkları mod* yapılandırmalarıyla yeniden eşlenir.
plugins {
    id("net.neoforged.moddev.legacyforge")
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

val modId = property("mod.id").toString()
val mixinConfig = "$modId.mixins.json"

legacyForge {
    version = "${property("deps.minecraft")}-${property("deps.forge")}"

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
        register(modId) {
            sourceSet(sourceSets["main"])
        }
    }
}

mixin {
    add(sourceSets["main"], "$modId.refmap.json")
    config(mixinConfig)
}

dependencies {
    annotationProcessor("org.spongepowered:mixin:0.8.5:processor")
}

tasks.named<Jar>("jar") {
    manifest.attributes["MixinConfigs"] = mixinConfig
}

// Mixin AP, hiç @Mixin sınıfı yokken refmap eşleme dosyasını (build/mixin/<refmap>.mappings.tsrg)
// üretmez; reobfJar da o dosyayı ister. İskelet boş mixin listesiyle derlensin diye yoksa boş
// bir TSRG2 başlığı yazılır. Port aşamasında gerçek mixin'ler gelince AP dosyayı kendisi üretir.
val mixinMappings = layout.buildDirectory.file("mixin/$modId.refmap.json.mappings.tsrg")
tasks.named("reobfJar") {
    doFirst {
        val f = mixinMappings.get().asFile
        if (!f.exists()) {
            f.parentFile.mkdirs()
            f.writeText("tsrg2 left right\n")
        }
    }
}

extra["releaseJar"] = "reobfJar"
apply(from = rootProject.file("gradle/common.gradle.kts"))
