pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    providers.environmentVariable("PATH_SYMBOL_REPO").orNull?.let { localRepo ->
      exclusiveContent {
        forRepository {
          maven {
            url = uri(localRepo)
            metadataSources {
              mavenPom()
              ignoreGradleMetadataRedirection()
            }
          }
        }
        filter { includeVersion("androidx.graphics", "graphics-path", "1.0.1") }
      }
    }
    google()
    mavenCentral()
  }
}

rootProject.name = "Calculator"

include(":app")
