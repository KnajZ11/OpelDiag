plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 22
        versionName = "0.22"
    }
}

dependencies {
    implementation(project(":core"))
}

