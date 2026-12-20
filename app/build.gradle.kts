plugins {
    id("opeldiag.android.app")
}

android {
    namespace = "com.opeldiag"

    defaultConfig {
        applicationId = "com.opeldiag"
        versionCode = 33
        versionName = "0.33"
    }
}

dependencies {
    implementation(project(":core"))
}

