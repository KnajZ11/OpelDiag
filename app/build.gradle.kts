plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 32
        versionName = "0.32"
    }
}

dependencies {
    implementation(project(":core"))
}

