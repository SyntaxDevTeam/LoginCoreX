pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://nexus.syntaxdevteam.pl/repository/maven-releases/")
    }
}

rootProject.name = "LoginCoreX"

include("logincorex-domain")
include("logincorex-api")
include("logincorex-auth")
include("logincorex-security")
include("logincorex-integrations")
include("logincorex-storage-api")
include("logincorex-storage-jdbc")
include("logincorex-paper")
include("logincorex-velocity")
