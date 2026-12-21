plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 40
        versionName = "0.40"
    }
}

dependencies {
    implementation(project(":core"))
}

