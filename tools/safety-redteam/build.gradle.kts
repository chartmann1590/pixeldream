// Runs PixelDream's prompt filter (the exact app code) over a list of prompts, for the
// red-team workflow. Build and run with: ./gradlew -p tools/safety-redteam run --args="..."
plugins {
    kotlin("jvm") version "2.1.20"
    application
}

repositories { mavenCentral() }



val modelSrc = "../../core-model/src/main/java"

sourceSets["main"].kotlin {
    srcDir("src")
    srcDir(modelSrc)
    include(
        "Main.kt",
        "com/hartmann/pixeldream/model/PromptSafetyChecker.kt",
        "com/hartmann/pixeldream/model/LocalPromptSafetyChecker.kt",
        "com/hartmann/pixeldream/model/SafetyInstructions.kt",
        "com/hartmann/pixeldream/model/safety/ImageSafetyPolicy.kt",
        "com/hartmann/pixeldream/model/safety/PromptNormalizer.kt",
        "com/hartmann/pixeldream/model/safety/SafetyLexicon.kt",
    )
}

application { mainClass.set("MainKt") }
