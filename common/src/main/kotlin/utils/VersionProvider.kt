package systems.choochoo.transit_data_archivers.common.utils

import picocli.CommandLine.IVersionProvider
import systems.choochoo.transit_data_archivers.common.configuration.loadApplicationVersion

class VersionProvider : IVersionProvider {
    override fun getVersion(): Array<String> {
        (val artifactId, val version, val commitId, val buildTimestamp) = loadApplicationVersion()

        return arrayOf(
            "$artifactId version $version",
            "Built from $commitId at $buildTimestamp"
        )
    }
}