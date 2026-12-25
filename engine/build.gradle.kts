plugins { id("org.jetbrains.kotlin.jvm") }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
dependencies { testImplementation("junit:junit:4.13.2") }
tasks.test { testLogging { events("failed", "skipped"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } }

// The same code as in the app, as a program that drives over new roads before they are published (repository nearly-there-app, data/check.jar).
tasks.register<Jar>("checker") {
    archiveFileName.set("check.jar"); manifest { attributes("Main-Class" to "app.nearlythere.engine.Check") }; duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(sourceSets.main.get().output); from({ configurations.runtimeClasspath.get().filter { it.name.endsWith(".jar") }.map(::zipTree) }) { exclude("META-INF/**") }
}
