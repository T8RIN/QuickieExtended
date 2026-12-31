import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.android.library)
  alias(libs.plugins.kotlin.parcelize)
  alias(libs.plugins.kotlin.dokka)
  id("maven-publish")
}

afterEvaluate {
  publishing {
    publications {
      create<MavenPublication>("mavenJava") {
        from(components["release"])
        groupId = "com.github.t8rin"
        artifactId = "quickie-foss"
      }
    }
  }
}

android {
  namespace = "io.github.g00fy2.quickie"
  resourcePrefix = "quickie"

  compileSdk = libs.versions.androidCompileSdk.get().toIntOrNull()
  sourceSets.getByName("main").kotlin.directories.add("../shared/src/main/kotlin")
  defaultConfig {
    minSdk = libs.versions.androidMinSdk.get().toIntOrNull()
  }
  buildFeatures {
    viewBinding = true
  }
  publishing {
    singleVariant("release")
  }
  testOptions {
    unitTests.all {
      it.useJUnitPlatform()
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    isCoreLibraryDesugaringEnabled = true
  }

  kotlin {
    compilerOptions.jvmTarget = JvmTarget.fromTarget(JavaVersion.VERSION_17.toString())
  }

}

dependencies {
  implementation(libs.coil)
  implementation(libs.androidx.appcompat)
  implementation(libs.androidx.core)

  implementation(libs.androidx.camera)
  implementation(libs.androidx.cameraLifecycle)
  implementation(libs.androidx.cameraPreview)
  implementation(libs.zxing.core)
  implementation(libs.zxing.cpp)

  testImplementation(libs.test.junitApi)
  testRuntimeOnly(libs.test.junitEngine)
  testRuntimeOnly(libs.test.junitPlatformLauncher)
  coreLibraryDesugaring(libs.desugaring)
  implementation(libs.material)

  api(libs.ez.vcard)
}

group = "io.github.g00fy2.quickie"
version = libs.versions.quickie.get()