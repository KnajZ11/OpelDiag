plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 36
        versionName = "0.36"
    }
}

dependencies {
    implementation(project(":core"))
}

