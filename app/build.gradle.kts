plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 42
        versionName = "0.42"
    }
}

dependencies {
    implementation(project(":core"))
}

