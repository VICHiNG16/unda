package app.undertone.core.testing

import app.undertone.core.domain.DetectionStateMachine
import app.undertone.core.domain.PackageClassifier
import app.undertone.core.model.CompletedListen
import app.undertone.core.model.CorpusFixture
import app.undertone.core.model.NowPlayingEmission
import kotlinx.serialization.json.Json
import java.io.File

object FixtureRunner {
    private val json = Json { ignoreUnknownKeys = true }

    fun loadCorpusFixtures(dir: File): List<CorpusFixture> =
        dir.listFiles { f -> f.isFile && f.extension == "json" }
            ?.sortedBy { it.name }
            ?.map { json.decodeFromString<CorpusFixture>(it.readText()) }
            ?: emptyList()

    data class RunResult(
        val emissions: List<NowPlayingEmission>,
        val listens: List<CompletedListen>,
    )

    fun run(fixture: CorpusFixture): RunResult {
        val classifier = PackageClassifier()
        classifier.updateConfig(
            classifier.getConfig().copy(
                ownPackageName = fixture.ownPackageName,
                youtubeOptIn = fixture.youtubeOptIn,
            ),
        )
        val machine = DetectionStateMachine(classifier)
        val emissions = mutableListOf<NowPlayingEmission>()
        val listens = mutableListOf<CompletedListen>()

        for (step in fixture.steps) {
            val result = if (step.tickOnly || step.sessions == null) {
                machine.onTick(step.atElapsedMs)
            } else {
                machine.onSessionsSnapshot(step.sessions!!, step.atElapsedMs)
            }
            emissions.addAll(result.nowPlayingEmissions)
            listens.addAll(result.completedListens)
        }
        return RunResult(emissions, listens)
    }
}
