import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
    alias(libs.plugins.google.services)
}

// La llave de firma vive fuera del proyecto (~/.config/parejawidget) para no subirla nunca a git.
val keystoreProps = Properties().apply {
    val f = file(System.getProperty("user.home") + "/.config/parejawidget/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.miguel.parejawidget"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.miguel.parejawidget"
        minSdk = 29
        targetSdk = 37
        versionCode = 27
        versionName = "0.21.0"
        // Repo de GitHub donde se publican los releases (owner/repo). Se rellena al crearlo.
        buildConfigField("String", "UPDATE_REPO", "\"jugandomiguel/naranjita_widget_app\"")
        buildConfigField("boolean", "TEST_APP", "false")
        // Servidor de avisos (push/). Vacío = sin avisos: solo la revisión cada ~15 min.
        buildConfigField("String", "PUSH_URL", "\"https://naranjita-avisos.miguelyellow232.workers.dev\"")
        manifestPlaceholders["appName"] = "Naranjita"
    }

    signingConfigs {
        create("release") {
            if (!keystoreProps.isEmpty) {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        // Segunda app en el mismo teléfono, para probar contra el emulador sin tocar la vinculación real.
        create("pruebas") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".pruebas"
            versionNameSuffix = "-pruebas"
            matchingFallbacks += "debug"
            buildConfigField("boolean", "TEST_APP", "true")
            manifestPlaceholders["appName"] = "Naranjita Pruebas"
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    dependenciesInfo { includeInApk = false }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    implementation(libs.coroutines.play)
    implementation(libs.glance.appwidget)
    implementation(libs.work.runtime)
    implementation(libs.code.scanner)
    implementation(libs.zxing)
    implementation(libs.exif)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.emoji.picker)
    testImplementation(libs.junit)
    testImplementation(libs.json) // en el teléfono org.json viene con Android
}
