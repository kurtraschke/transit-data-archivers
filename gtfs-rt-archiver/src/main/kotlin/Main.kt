@file:OptIn(ExperimentalHoplite::class)

package systems.choochoo.transit_data_archivers.gtfsrt

import com.sksamuel.hoplite.ConfigException
import com.sksamuel.hoplite.ConfigLoaderBuilder
import com.sksamuel.hoplite.ExperimentalHoplite
import com.sksamuel.hoplite.addFileSource
import com.sksamuel.hoplite.sources.EnvironmentVariablesPropertySource
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.instrument.binder.jvm.ClassLoaderMetrics
import io.micrometer.core.instrument.binder.jvm.JvmGcMetrics
import io.micrometer.core.instrument.binder.jvm.JvmMemoryMetrics
import io.micrometer.core.instrument.binder.jvm.JvmThreadMetrics
import io.micrometer.core.instrument.binder.system.DiskSpaceMetrics
import io.micrometer.core.instrument.binder.system.ProcessorMetrics
import io.micrometer.core.instrument.binder.system.UptimeMetrics
import io.prometheus.metrics.core.metrics.Info
import io.prometheus.metrics.exporter.httpserver.HTTPServer
import picocli.CommandLine
import picocli.CommandLine.*
import systems.choochoo.transit_data_archivers.common.utils.VersionProvider
import java.io.File
import java.nio.file.Path
import kotlin.reflect.jvm.javaMethod
import kotlin.system.exitProcess
import kotlin.time.toKotlinInstant


private const val ENV_PREFIX = "GTFS_RT_ARCHIVER_"

private val log = KotlinLogging.logger {}

@Command(
    name = "gtfs-rt-archiver",
    description = ["Archive GTFS-rt feeds to a ClickHouse database"],
    mixinStandardHelpOptions = true,
    usageHelpAutoWidth = true,
    versionProvider = VersionProvider::class,
)
internal fun runArchiver(
    @Option(names = ["--one-shot"], description = ["Enable one-shot mode: archive each feed once, then exit"])
    oneShot: Boolean = false,

    @Parameters(index = "0", description = ["Path to configuration file"], paramLabel = "<file>")
    configurationFile: Path
): Int {
    val configuration = try {
        ConfigLoaderBuilder.defaultWithoutPropertySources()
            .addPropertySource(EnvironmentVariablesPropertySource(prefix = ENV_PREFIX))
            .addFileSource(configurationFile.toFile())
            .withExplicitSealedTypes()
            .strict()
            .build()
            .loadConfigOrThrow<Configuration>()
    } catch (ce: ConfigException) {
        log.error(ce) { "Could not load configuration file" }

        return ExitCode.USAGE
    }

    configuration.feeds
        .groupingBy { (val producer, val feed) -> Pair(producer, feed) }
        .eachCount()
        .filterValues { it > 1 }
        .apply {
            if (isNotEmpty()) {
                forEach {
                    log.error {
                        "Feed ${it.key.first} ${it.key.second} is defined more than once; feed names must be unique"
                    }
                }
                return ExitCode.USAGE
            }
        }

    val af = DaggerArchiverFactory
        .builder()
        .configuration(configuration)
        .oneShot(oneShot)
        .build()

    val theArchiver = af.archiver()
    (val groupId, val artifactId, val version, val commitId, val branch, val buildTimestamp) = af.appVersion()
    val shutdownListener = af.schedulerShutdownListener()
    val errorListener = af.schedulerErrorListener()

    val meterRegistry = af.prometheusMeterRegistry()

    ClassLoaderMetrics().bindTo(meterRegistry)
    JvmMemoryMetrics().bindTo(meterRegistry)
    JvmGcMetrics().bindTo(meterRegistry)
    JvmThreadMetrics().bindTo(meterRegistry)
    UptimeMetrics().bindTo(meterRegistry)
    ProcessorMetrics().bindTo(meterRegistry)
    DiskSpaceMetrics(File(System.getProperty("user.dir"))).bindTo(meterRegistry)

    Info.builder()
        .name("gtfs_rt_archiver_info")
        .help("gtfs-rt-archiver version info")
        .labelNames("group", "artifact", "version", "branch", "commit", "buildTimestamp")
        .register(meterRegistry.prometheusRegistry)
        .setLabelValues(
            groupId,
            artifactId,
            version,
            branch,
            commitId,
            buildTimestamp.toKotlinInstant().epochSeconds.toString()
        )

    val server = if (configuration.metrics.enabled) {
        HTTPServer.builder()
            .registry(meterRegistry.prometheusRegistry)
            .hostname(configuration.metrics.hostname)
            .port(configuration.metrics.port)
            .buildAndStart()
    } else {
        null
    }

    theArchiver.start()

    if (shutdownListener.schedulerStarted) {
        shutdownListener.schedulerShutdownLatch.await()
    }

    theArchiver.stop()
    server?.stop()

    return if (errorListener.schedulerTerminatedWithError) {
        ExitCode.SOFTWARE
    } else {
        ExitCode.OK
    }
}

fun main(args: Array<String>): Unit = exitProcess(CommandLine(::runArchiver.javaMethod).execute(*args))