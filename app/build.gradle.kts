plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 29
        versionName = "0.29"
    }
}

dependencies {
    implementation(project(":core"))
}

