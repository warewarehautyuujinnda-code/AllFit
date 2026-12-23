plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// 「どのビルドが端末に入っているか」を本人が見分けられるようにするための表示名。
// CI では Actions の実行番号とコミットが入り、手元のビルドでは (local) になる。
val buildLabel: String = run {
    val runNumber = System.getenv("GITHUB_RUN_NUMBER")
    val shortSha = System.getenv("GITHUB_SHA")?.take(7)
    when {
        runNumber != null && shortSha != null -> "1.0 (build $runNumber / $shortSha)"
        runNumber != null -> "1.0 (build $runNumber)"
        else -> "1.0 (local)"
    }
}

// Google Play 向けのビルド時だけ PLAY_VERSION_CODE（正の整数）を渡して単調増加させる。
// 未指定時（サイドロード用 APK・preview・手元ビルド）は従来どおり 1 固定のままにし、
// 同じ versionCode での入れ直しやダウングレードを妨げない。
val resolvedVersionCode: Int = System.getenv("PLAY_VERSION_CODE")
    ?.trim()
    ?.toIntOrNull()
    ?.takeIf { it > 0 }
    ?: 1

// Google Play アップロード用の署名鍵。GitHub Secrets などから環境変数で 4 つすべて
// 渡されたときだけ有効にし、リポジトリ内には本番の秘密鍵もパスワードも置かない。
val playKeystorePath: String? = System.getenv("PLAY_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
val playKeystorePassword: String? = System.getenv("PLAY_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
val playKeyAlias: String? = System.getenv("PLAY_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val playKeyPassword: String? = System.getenv("PLAY_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val hasPlaySigningConfig: Boolean =
    playKeystorePath != null &&
        playKeystorePassword != null &&
        playKeyAlias != null &&
        playKeyPassword != null

android {
    namespace = "com.hinata.fitlog"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hinata.fitlog"
        minSdk = 26
        targetSdk = 35
        // 通常は 1 固定（サイドロードで古い版へ戻す行き来を通すため）。
        // Google Play 向け AAB のビルド時のみ PLAY_VERSION_CODE で単調増加させる。
        versionCode = resolvedVersionCode
        versionName = buildLabel

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // サイドロード版・preview 版・手元ビルドはリポジトリ内の共有鍵（debug.keystore）で署名する。
    // Google Play 向けビルドのときだけ、環境変数で渡された専用のアップロード鍵（playUpload）を使う。
    signingConfigs {
        getByName("debug") {
            storeFile = file("../keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (hasPlaySigningConfig) {
            create("playUpload") {
                storeFile = file(playKeystorePath!!)
                storePassword = playKeystorePassword
                keyAlias = playKeyAlias
                keyPassword = playKeyPassword
            }
        }
    }

    buildTypes {
        release {
            // 端末に配るのはこの release ビルド。debug ビルドはマニフェストに
            // android:debuggable="true" が付くため、Play プロテクトにサイドロードを
            // ブロックされやすく、デバッグ用ツールを同梱するぶんサイズも大きい。
            // R8 は Room / kotlinx.serialization を壊しうるので今は有効にしない。
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasPlaySigningConfig) {
                signingConfigs.getByName("playUpload")
            } else {
                signingConfigs.getByName("debug")
            }
        }

        // PR やブランチの変更を試すための別パッケージ版（com.hinata.fitlog.preview）。
        // Play ストア版の本番 FitLog（com.hinata.fitlog）と端末内で共存できるため、
        // 毎日の実データや本番アプリに影響を与えずに新機能を試せる。
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release", "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        // アプリ内にバージョンを出すために BuildConfig.VERSION_NAME を使う
        buildConfig = true
    }
}

// DB の構造を版ごとに app/schemas へ書き出す。次に版を上げるときの、前の版の正解として残す
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    debugImplementation(libs.androidx.ui.tooling)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Room（ローカルDB）
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // JSON（書き出し・読み込み用）
    implementation(libs.kotlinx.serialization.json)

    // 記録詳細の経路を衛星写真の地図に重ねて描く。Google Maps SDK と違いAPIキーが要らない
    implementation(libs.osmdroid.android)

    // 単体テスト。domain パッケージは Android に依存しないため JVM 上でそのまま動かせる
    testImplementation(libs.junit)
    // DB のマイグレーションは Android の SQLite が要るので、JVM 上で動く代わりの Android を使う
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
