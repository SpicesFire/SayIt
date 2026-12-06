// Forge — 26.x: ForgeGradle 7 (obfuscation'sız MC, reobf yok). Resmi Forge 26.3 MDK düzeni.
plugins {
    id("net.minecraftforge.gradle")
}

val modId = property("mod.id").toString()
val mixinConfig = "$modId.mixins.json"

minecraft {
    runs {
        configureEach {
            workingDir.set(layout.projectDirectory.dir("run"))
            systemProperty("eventbus.api.strictRuntimeChecks", "true")
            // Geliştirmede mixin yapılandırması komut satırından verilir (jar'da manifest'ten).
            args("--mixin.config=$mixinConfig")
        }
        register("client") {
            args("--username", "SpicesFire")
        }
        register("server") {
            args("--nogui")
        }
    }
}

repositories {
    minecraft.mavenizer(this)
    maven(fg.forgeMaven)
    maven(fg.minecraftLibsMaven)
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
    implementation(minecraft.dependency("net.minecraftforge:forge:${property("deps.minecraft")}-${property("deps.forge")}"))
    annotationProcessor("net.minecraftforge:eventbus-validator:7.0.6")
}

tasks.named<Jar>("jar") {
    // Forge, mixin yapılandırmasını jar manifest'inden bulur.
    manifest.attributes["MixinConfigs"] = mixinConfig
}

extra["releaseJar"] = "jar"
apply(from = rootProject.file("gradle/common.gradle.kts"))
