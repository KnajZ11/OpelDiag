plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 31
        versionName = "0.31"
    }
}

dependencies {
    implementation(project(":core"))
}

