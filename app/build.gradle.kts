plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 41
        versionName = "0.41"
    }
}

dependencies {
    implementation(project(":core"))
}

