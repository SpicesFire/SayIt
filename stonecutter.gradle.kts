// Kök (Stonecutter denetleyici) betiği. Yükleyici eklentileri burada tek sürümle
// sınıf yoluna alınır (apply false); her düğüm kendi betiğinde uygular.
plugins {
    id("dev.kikugie.stonecutter")
    id("net.fabricmc.fabric-loom") version "1.18.2" apply false
    id("net.fabricmc.fabric-loom-remap") version "1.18.2" apply false
    id("net.neoforged.moddev") version "2.0.147" apply false
    id("net.neoforged.moddev.legacyforge") version "2.0.147" apply false
    id("net.minecraftforge.gradle") version "7.0.40" apply false
}

stonecutter active file(".sc_active_version")

val modVersion = property("mod.version").toString()

stonecutter parameters {
    // Yükleyici sabitleri: Java'da  //? if fabric {  /  //? if neoforge {  /  //? if forge {
    constants.match(current.project.substringAfterLast('-'), "fabric", "neoforge", "forge")
    // Değer değişimleri: Java'da  /*$ minecraft*/ "26.3";
    swaps["minecraft"] = "\"${current.version}\";"
    swaps["mod_version"] = "\"$modVersion\";"

    // ---- Metin değişimleri (iki yönlü; depodaki metin 26.3 hâlidir) ----
    // Koşul DOĞRU iken sol desen sağ metne çevrilir, YANLIŞ iken tersi. Yalnız birebir (geri
    // döndürülebilir) ad değişiklikleri buraya; imzası değişen çağrılar Java'da //? koşuluyla ya
    // da com.spicesfire.sayitenglish.Compat yardımcılarıyla çözülür.
    fun adDegisimi(kosul: String, yeni: String, eski: String) {
        replacements.regex(eval(current.version, kosul)) {
            val b = "\\b" // regex sözcük sınırı
            replace(b + Regex.escape(eski) + b, yeni, b + Regex.escape(yeni) + b, eski)
        }
    }
    // 1.21.11: ResourceLocation -> Identifier (aynı paket, aynı yöntemler).
    adDegisimi(">=1.21.11", "Identifier", "ResourceLocation")
    // 1.21.5: MobEffects sabitlerinin yeni adları.
    adDegisimi(">=1.21.5", "MobEffects.SPEED", "MobEffects.MOVEMENT_SPEED")
    adDegisimi(">=1.21.5", "MobEffects.SLOWNESS", "MobEffects.MOVEMENT_SLOWDOWN")
    adDegisimi(">=1.21.5", "MobEffects.NAUSEA", "MobEffects.CONFUSION")
    adDegisimi(">=1.21.5", "MobEffects.STRENGTH", "MobEffects.DAMAGE_BOOST")
    adDegisimi(">=1.21.5", "MobEffects.INSTANT_HEALTH", "MobEffects.HEAL")
}

// Tüm düğümleri derle + jar'ları build/libs/<sürüm>/ altına topla:  gradlew buildAll
tasks.register("buildAll") {
    group = "build"
    description = "Builds every Stonecutter node and collects the release jars into build/libs/<version>/"
    dependsOn(subprojects.map { "${it.path}:buildAndCollect" })
}
