// Tüm düğümlerin ortak ayarları. Her yükleyici betiği en sonda uygular:
//   extra["releaseJar"] = "<yayın jar görevi>"; apply(from = rootProject.file("gradle/common.gradle.kts"))
// Not: script plugin olduğu için burada yalnız Gradle API'si kullanılır (Loom/MDG/FG sınıfları yok).

val modId = property("mod.id").toString()
val modVersion = property("mod.version").toString()
val mc = property("deps.minecraft").toString()
val loader = name.substringAfterLast('-')
val javaVer = property("java.version").toString().toInt()

version = modVersion
group = property("mod.group").toString()
extensions.configure<BasePluginExtension> {
    archivesName.set("$modId-$loader-$mc")
}

extensions.configure<JavaPluginExtension> {
    toolchain.languageVersion.set(JavaLanguageVersion.of(javaVer))
    sourceCompatibility = JavaVersion.toVersion(javaVer)
    targetCompatibility = JavaVersion.toVersion(javaVer)
}
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(javaVer)
}

// ---- Meta veri: src/main/templates/{common,<loader>}/ -> build/generated/modMetadata ----
// ${...} değişkenleri: mod_* (kök gradle.properties), minecraft, loader, java_version,
// mixin_java ve düğümün gradle.properties'indeki her "meta.x_y" -> ${meta_x_y}.
val templateProps: Map<String, String> = buildMap {
    put("mod_id", modId)
    put("mod_name", property("mod.name").toString())
    put("mod_version", modVersion)
    put("mod_authors", property("mod.authors").toString())
    put("mod_license", property("mod.license").toString())
    put("mod_description", property("mod.description").toString())
    put("minecraft", mc)
    put("loader", loader)
    put("java_version", javaVer.toString())
    put("mixin_java", if (javaVer >= 21) "JAVA_21" else "JAVA_17")
    project.properties.filterKeys { it.startsWith("meta.") }.forEach { (k, v) ->
        put(k.replace('.', '_'), v.toString())
    }
}
val generateModMetadata = tasks.register<Copy>("generateModMetadata") {
    group = "build"
    inputs.properties(templateProps)
    from(rootProject.file("src/main/templates/common"))
    from(rootProject.file("src/main/templates/$loader"))
    filteringCharset = "UTF-8"
    expand(templateProps)
    into(layout.buildDirectory.dir("generated/modMetadata"))
}
extensions.getByType<SourceSetContainer>().named("main") {
    resources.srcDir(generateModMetadata)
}

// ---- Sürüme özel kaynaklar ----
// Ortak kaynaklar (src/main/resources) 26.x biçimindedir. Eski MC sürümleri için:
//  * src/main/overlays/<katman>/ — aynı yoldaki ortak dosyanın YERİNE geçer (ya da yeni dosya ekler);
//  * aşağıdaki kurallar ortak dosyaları dışarıda bırakır / yeniden adlandırır.
// Katmanlar:  mc-1.20   -> MC < 1.21   (çoğul veri klasörleri advancements/recipes, eski JSON biçimi)
//             mc-1.21.1 -> 1.21 <= MC < 1.21.2 (eski tarif malzeme biçimi, başarım arka plan yolu)
fun surumParcalari(v: String) = v.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
fun mcEnAz(v: String): Boolean {
    val a = surumParcalari(mc)
    val b = surumParcalari(v)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return true
}
val katmanKoku = rootProject.file("src/main/overlays")
val katmanlar = buildList {
    if (!mcEnAz("1.21")) add("mc-1.20")
    if (mcEnAz("1.21") && !mcEnAz("1.21.2")) add("mc-1.21.1")
}.map { File(katmanKoku, it) }.filter { it.isDirectory }

tasks.named<ProcessResources>("processResources") {
    // Katmanın getirdiği yollar ortak kaynaklardan ALINMAZ (katmandaki sürüm kazanır).
    val ustuneYazilan = katmanlar.flatMap { d ->
        fileTree(d).files.map { it.relativeTo(d).invariantSeparatorsPath }
    }.toSet()
    val katmanYolu = katmanKoku.absolutePath
    exclude { el -> !el.isDirectory && el.relativePath.pathString in ustuneYazilan
            && !el.file.absolutePath.startsWith(katmanYolu) }
    katmanlar.forEach { from(it) }

    // 1.20.x: veri klasörleri çoğul. Biçimi değişen tarif/başarım dosyaları mc-1.20 katmanından gelir
    // (recipes/, advancements/); biçimi aynı kalan ganimet tabloları ve etiketler burada otomatik çoğullanır.
    if (!mcEnAz("1.21")) {
        exclude("data/$modId/advancement/**", "data/$modId/recipe/**", "data/$modId/enchantment/**")
        val cogul = mapOf("loot_table/" to "loot_tables/", "tags/block/" to "tags/blocks/",
                "tags/item/" to "tags/items/", "tags/entity_type/" to "tags/entity_types/",
                "tags/fluid/" to "tags/fluids/", "tags/game_event/" to "tags/game_events/")
        eachFile {
            val p = path
            if (p.startsWith("data/")) {
                val ns = p.substringAfter("data/").substringBefore('/')
                val kalan = p.substringAfter("data/$ns/")
                cogul.entries.firstOrNull { kalan.startsWith(it.key) }?.let {
                    path = "data/$ns/" + it.value + kalan.removePrefix(it.key)
                }
            }
        }
    }
    // 1.21.4 öncesi: assets/<ns>/items/ eşya modeli tanımları yok.
    if (!mcEnAz("1.21.4")) {
        exclude("assets/$modId/items/**")
    }
    // GeckoLib kullanılırsa (MC < 1.21.2 = GeckoLib 4): geckolib/models -> geo/, geckolib/animations -> animations/.
    if (!mcEnAz("1.21.2")) {
        eachFile {
            if (path.startsWith("assets/$modId/geckolib/models/")) {
                path = path.replace("assets/$modId/geckolib/models/", "assets/$modId/geo/")
            } else if (path.startsWith("assets/$modId/geckolib/animations/")) {
                path = path.replace("assets/$modId/geckolib/animations/", "assets/$modId/animations/")
            }
        }
    }
    includeEmptyDirs = false
}

tasks.withType<Jar>().configureEach {
    from(rootProject.file("LICENSE")) { rename { "LICENSE_$modId" } }
}

// ---- Vosk (çevrimdışı ses tanıma) modun İÇİNE gömülür ----
// org.vosk sınıfları + yerel kütüphaneler (win32-x86-64/, linux-x86-64/, darwin/) doğrudan jar'a girer.
// JNA gömülmez: Minecraft zaten JNA ile gelir. Ses MODELİ jar'da değil; ilk kullanımda indirilir.
val voskVersion = property("vosk.version").toString()
val whisperJniVersion = property("whisperjni.version").toString()
val shade = configurations.create("shade") { isTransitive = false }
dependencies {
    add("shade", "com.alphacephei:vosk:$voskVersion")
    add("compileOnly", "com.alphacephei:vosk:$voskVersion") { isTransitive = false }
    // whisper.cpp JNI (io.github.givimad.whisperjni + win-amd64/, debian-*/, macos-*/ yerel kütüphaneleri)
    add("shade", "io.github.givimad:whisper-jni:$whisperJniVersion")
    add("compileOnly", "io.github.givimad:whisper-jni:$whisperJniVersion") { isTransitive = false }
    // Kuromoji (Japanese readings, Apache 2.0): its classes and IPADIC dictionary go straight into the mod jar
    val kuromoji = rootProject.files("libs/kuromoji-core-0.9.0.jar", "libs/kuromoji-ipadic-0.9.0.jar")
    add("shade", kuromoji)
    // 1.3.7 sherpa-onnx (Apache 2.0): the built-in teacher voice (Piper voices run inside the game, no program
    // to install). The Java classes and the native libraries (sherpa-onnx/native/<os>-<arch>/) go into the mod jar.
    val sherpa = rootProject.fileTree("libs/sherpa-onnx") { include("*.jar") }
    add("shade", sherpa)
    add("compileOnly", rootProject.files("libs/sherpa-onnx/sherpa-onnx-jvm-1.13.8.jar"))
}
// Gömülecek kütüphaneler açılıp modun KENDİ çıktısına eklenir: hem yayın jar'ına girer hem de test istemcisi
// (runClient) onları modun içinde görür. Ayrı kütüphane olarak eklemek Forge/NeoForge modül sisteminde
// "NoClassDefFoundError: org/vosk/..." verdi — böylece test, kullanıcıların alacağı jar ile aynı düzende çalışır.
val unpackShaded = tasks.register<Sync>("unpackShaded") {
    from(shade.elements.map { els -> els.map { zipTree(it) } }) {
        exclude("META-INF/**", "module-info.class")
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    into(layout.buildDirectory.dir("shaded"))
}
extensions.getByType<SourceSetContainer>().named("main") {
    output.dir(mapOf("builtBy" to unpackShaded), layout.buildDirectory.dir("shaded"))
}
tasks.withType<Jar>().configureEach {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

// ---- Yayın jar'ını kökteki build/libs/<sürüm>/ klasörüne kopyala ----
val releaseJar = extra["releaseJar"].toString()
tasks.register<Copy>("buildAndCollect") {
    group = "build"
    dependsOn("build")
    from(tasks.named(releaseJar))
    into(rootProject.layout.buildDirectory.dir("libs/$modVersion"))
}
