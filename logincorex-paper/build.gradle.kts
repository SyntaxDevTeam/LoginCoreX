plugins {
    kotlin("jvm")
    alias(libs.plugins.paperweight.userdev)
    alias(libs.plugins.shadow)
    alias(libs.plugins.run.paper)
    alias(libs.plugins.permission.catalog)
}

// Permission catalog for the role generator on SyntaxDevTeam.pl. paper-plugin.yml is the one source of
// permissions, including the ones only the Velocity module checks; every module's code is checked.
permissionCatalog {
    pluginName.set("LoginCoreX")
    namespace.set("logincorex")
    sources.from(rootProject.subprojects.map { it.file("src/main/kotlin") }.filter { it.isDirectory })
    // roles.yml roles as logincorex.role.<role> (SyntaxCore RoleBundles); the templates are the default roles.yml
    roleBundles.set(true)
}

repositories {
    mavenCentral()
    maven("https://nexus.syntaxdevteam.pl/repository/maven-snapshots/") {
        name = "syntaxSnapshots"
        content { includeGroup("pl.syntaxdevteam") }
    }
    maven("https://nexus.syntaxdevteam.pl/repository/maven-releases/") {
        name = "syntaxReleases"
        content { includeGroup("pl.syntaxdevteam") }
    }
}

// The published SyntaxCore JAR embeds Adventure. Package its remaining classes and
// resources locally so the platform supplies the native Adventure types.
val syntaxCoreBundle = configurations.create("syntaxCoreBundle") {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    add(syntaxCoreBundle.name, libs.syntaxcore.paper)
    // Independent compilation against each 26.x Paper bundle is required for our
    // NMS premium login adapter; this property drives the compatibility matrix.
    paperweight.paperDevBundle(providers.gradleProperty("paperDevBundleVersion")
        .getOrElse(libs.versions.paper.api.get()))
    implementation(project(":logincorex-api"))
    implementation(project(":logincorex-auth"))
    implementation(project(":logincorex-domain"))
    implementation(project(":logincorex-security"))
    implementation(project(":logincorex-storage-jdbc"))
    implementation(project(":logincorex-storage-api"))
    implementation(project(":logincorex-integrations"))
    compileOnly(libs.syntaxcore.paper)
    // SyntaxLoader supplies Kotlin and MessageHandler at runtime.
    compileOnly(libs.kotlin.stdlib)
    compileOnly(libs.messagehandler.paper)
    compileOnly(libs.luckperms.api)
    compileOnly(libs.snakeyaml)
    testImplementation(libs.kotlin.test)
}

val runtimeLibraries = mapOf(
    "kotlin" to libs.kotlin.stdlib.get().toString(),
    "messagehandler" to libs.messagehandler.paper.get().toString(),
    "hikari" to libs.hikari.get().toString(),
    "sqlite" to libs.sqlite.jdbc.get().toString(),
    "mysql" to libs.mysql.jdbc.get().toString(),
    "mariadb" to libs.mariadb.jdbc.get().toString(),
    "postgresql" to libs.postgresql.jdbc.get().toString(),
    "argon2" to libs.argon2.jvm.get().toString(),
    "gson" to libs.gson.get().toString(),
)
val pluginVersion = project.version.toString()

tasks {
    build { dependsOn(shadowJar) }

    runServer {
        minecraftVersion(libs.versions.minecraft.get())
        runDirectory(rootProject.file("run"))
        jvmArgs("-Xms2G", "-Xmx2G", "-Dcom.mojang.eula.agree=true")
    }

    processResources {
        val libraries = runtimeLibraries
        val props = mapOf("version" to pluginVersion)
        inputs.properties(props + libraries)
        filesMatching("paper-plugin.yml") { expand(props) }
        filesMatching("paper-libraries.yml") { expand(libraries) }
    }

    shadowJar {
        from({ zipTree(syntaxCoreBundle.singleFile) }) {
            exclude("net/kyori/**", "META-INF/versions/**/net/kyori/**", "META-INF/services/net.kyori.*")
            exclude("kotlin/**", "META-INF/versions/**/kotlin/**", "META-INF/*.kotlin_module")
            exclude("META-INF/MANIFEST.MF", "META-INF/maven/**", "**/module-info.class")
        }
        archiveBaseName.set("LoginCoreX-Paper")
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        archiveClassifier.set("")
        mergeServiceFiles()
        filesMatching("META-INF/services/**") { duplicatesStrategy = DuplicatesStrategy.INCLUDE }
        filesMatching("META-INF/*.kotlin_module") { duplicatesStrategy = DuplicatesStrategy.INCLUDE }
        dependencies {
            exclude(dependency("org.jetbrains.kotlin:kotlin-stdlib.*"))
            // Paper PluginLoader supplies these libraries, including native JDBC/Argon2 resources.
            exclude(dependency("pl.syntaxdevteam:messageHandler-paper"))
            exclude(dependency("com.zaxxer:HikariCP"))
            exclude(dependency("org.xerial:sqlite-jdbc"))
            exclude(dependency("com.mysql:mysql-connector-j"))
            exclude(dependency("org.mariadb.jdbc:mariadb-java-client"))
            exclude(dependency("org.postgresql:postgresql"))
            exclude(dependency("de.mkammerer:.*"))
            exclude(dependency("com.google.code.gson:gson"))
        }
    }

    test { useJUnitPlatform() }
}
