pluginManagement {
    // Правило об именах тестов — общее с приложением: сервер собирается отдельной сборкой,
    // но тесты тут пишут те же люди и теми же привычками.
    includeBuild("../build-logic")
    repositories {
        // `google()` — ради Android-плагина: он сам серверу не нужен, но лежит в зависимостях
        // `build-logic`, а та сборка общая с приложением.
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
rootProject.name = "kcal-server"
