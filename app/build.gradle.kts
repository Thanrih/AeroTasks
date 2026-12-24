import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// URL e chave PUBLICÁVEL do Supabase (nunca a service_role). Ficam no local.properties.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun localProp(name: String, env: String): String =
    providers.environmentVariable(env).orNull ?: localProps.getProperty(name, "")
fun quoted(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\""
val releaseStore = providers.environmentVariable("ANDROID_KEYSTORE_PATH").orNull

android {
    namespace = "app.casinha"
    compileSdk {
        version = release(36) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.casinha"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.gradleProperty("appVersionCode").orElse("1").get().toInt()
        versionName = providers.gradleProperty("appVersionName").orElse("0.2.0").get()
        buildConfigField("String", "SUPABASE_URL", quoted(localProp("supabase.url", "SUPABASE_URL")))
        buildConfigField("String", "SUPABASE_KEY", quoted(localProp("supabase.publishableKey", "SUPABASE_PUBLISHABLE_KEY")))
    }

    signingConfigs {
        if (releaseStore != null) {
            create("distribution") {
                storeFile = file(releaseStore)
                storePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            // CI usa uma chave fixa. A chave de debug continua disponível só no teste local.
            isMinifyEnabled = false
            check(System.getenv("CI") != "true" || releaseStore != null) {
                "CI requer ANDROID_KEYSTORE_PATH e os secrets de assinatura configurados no GitHub Actions."
            }
            signingConfig = signingConfigs.getByName(if (releaseStore != null) "distribution" else "debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                test.systemProperty("roborazzi.test.record", "true")
                test.systemProperty("robolectric.dependency.repo.url", "https://repo1.maven.org/maven2")
                // repassa ajustes de rede da máquina (ex.: certificados do Windows), se houver
                System.getProperty("javax.net.ssl.trustStoreType")?.let { test.systemProperty("javax.net.ssl.trustStoreType", it) }
                System.getProperty("java.io.tmpdir")?.let { test.systemProperty("java.io.tmpdir", it) }
            }
        }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.realtime)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.androidx.work)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
}
