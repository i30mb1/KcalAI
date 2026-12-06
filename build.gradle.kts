// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.android.asset.pack) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.play.publisher) apply false
    // Применяется ниже, каждому модулю: здесь — только чтобы попасть в classpath сборки.
    id("n7.kcalai.test-names") apply false
}

/*
 * Проверка имён тестов — всем модулям сразу, а не по одному в каждом build.gradle.kts:
 * правило касается любого теста, где бы он ни лежал, и новый модуль обязан попасть под него
 * без того, чтобы кто-то вспомнил подключить плагин.
 */
subprojects {
    apply(plugin = "n7.kcalai.test-names")
}
