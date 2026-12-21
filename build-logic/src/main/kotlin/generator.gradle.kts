import org.jetbrains.kotlin.gradle.dsl.KotlinProjectExtension
import kotlin.io.path.createDirectories

project.plugins.withId("org.jetbrains.kotlin.jvm") {
    val detektGenerator = configurations.dependencyScope("detektGenerator")
    val detektGeneratorClasspath = configurations.resolvable("detektGeneratorClasspath") {
        extendsFrom(detektGenerator)
    }

    dependencies {
        detektGenerator(project(":detekt-generator"))
    }

    val kotlinExtension = project.extensions.getByType<KotlinProjectExtension>()
    val mainSourceSet = kotlinExtension.sourceSets.getByName("main")
    val kotlinDirs = mainSourceSet.kotlin.sourceDirectories
    val generatedDetektDir = project.layout.buildDirectory.map { it.dir("generated").dir("detekt").asFile }
    val configDir = generatedDetektDir.map { it.resolve("config") }
    val documentationDir = generatedDetektDir.map { it.resolve("documentation") }

    val generateConfig = tasks.register<JavaExecCacheable>("generateConfig") {
        inputs.files(kotlinDirs)
            .withPathSensitivity(PathSensitivity.RELATIVE)
        outputs.dir(generatedDetektDir)

        classpath = files(detektGeneratorClasspath)
        mainClass = "dev.detekt.generator.Main"

        doFirst {
            generatedDetektDir.get().deleteRecursively()
            configDir.get().toPath().createDirectories()
            documentationDir.get().toPath().createDirectories()
        }

        argumentProviders.add {
            listOf(
                "--input",
                kotlinDirs.filter { it.exists() }.joinToString(","),
                "--documentation",
                documentationDir.get().toString(),
                "--config",
                configDir.get().toString(),
            )
        }
    }

    val extension = project.extensions.create<DetektGeneratorExtension>("detektGeneratorConfig").apply {
        addConfigToResources.convention(true)
    }

    val copyConfigToResources = tasks.register<Copy>("copyConfigToResources") {
        onlyIf { extension.addConfigToResources.get() }
        dependsOn(generateConfig)
        from(configDir)
        into(mainSourceSet.resources.srcDirs.single().resolve("config"))
        include("config.yml")
    }

    val generatedConfig = configurations.consumable("generatedConfig")
    val generatedDeprecations = configurations.consumable("generatedDeprecations")
    val generatedDocumentation = configurations.consumable("generatedDocumentation")

    artifacts {
        add(generatedConfig.name, configDir.map { it.resolve("config.yml") }) {
            builtBy(generateConfig)
        }
        add(generatedDeprecations.name, configDir.map { it.resolve("deprecation.properties") }) {
            builtBy(generateConfig)
        }
        add(generatedDocumentation.name, documentationDir) {
            builtBy(generateConfig)
        }
    }

    if (extension.addConfigToResources.get()) {
        tasks.named("processResources").configure {
            inputs.files(copyConfigToResources)
                .withPathSensitivity(PathSensitivity.RELATIVE)
        }
        tasks.named("sourcesJar").configure {
            inputs.files(copyConfigToResources)
                .withPathSensitivity(PathSensitivity.RELATIVE)
        }
    }
}

interface DetektGeneratorExtension {
    val addConfigToResources: Property<Boolean>
}

@CacheableTask
abstract class JavaExecCacheable : JavaExec()
