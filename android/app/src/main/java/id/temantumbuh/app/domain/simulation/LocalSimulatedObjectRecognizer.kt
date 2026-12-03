package id.temantumbuh.app.domain.simulation

import id.temantumbuh.app.domain.model.SIMULATION_DISCLAIMER
import id.temantumbuh.app.domain.model.SimulationConfig
import androidx.annotation.StringRes
import id.temantumbuh.app.domain.model.SimulationResult
import id.temantumbuh.app.R

/** One of the six demo objects (keys as in the learning content seed: `apple`, `ball`, ...). */
data class DemoObject(val label: String, val wordId: String, val wordEn: String, @StringRes val group: Int)

/** The six demo objects, in display order (each has a cartoon drawing in the UI). */
val DEMO_OBJECTS = listOf(
    DemoObject("apple", "Apel", "Apple", R.string.object_group_kitchen),
    DemoObject("ball", "Bola", "Ball", R.string.object_group_toy),
    DemoObject("cat", "Kucing", "Cat", R.string.object_group_animal),
    DemoObject("car", "Mobil", "Car", R.string.object_group_toy),
    DemoObject("elephant", "Gajah", "Elephant", R.string.object_group_animal),
    DemoObject("book", "Buku", "Book", R.string.object_group_home),
)

fun demoObject(label: String?): DemoObject? = DEMO_OBJECTS.firstOrNull { it.label == label }

/**
 * Debug demo mode (ADR 0017, TT-027 decision 1): Object Detection simulation computed on the device, so the
 * write guard never sees `POST simulation/object`. Still a simulation: no camera frame is read, no model or
 * ML library exists; the parent picks the object and the result always has mode `SIMULATED` and the
 * required disclaimer. The admin switch (`object_enabled` in the server config) is respected.
 */
class LocalSimulatedObjectRecognizer(private val objects: List<DemoObject> = DEMO_OBJECTS) : ObjectRecognizer {
    override fun availableLabels(config: SimulationConfig): List<String> = objects.map { it.label }

    override suspend fun recognize(config: SimulationConfig, selectedLabel: String, sessionId: String?): RecognitionOutcome {
        if (!config.objectEnabled) return RecognitionOutcome.Disabled
        if (objects.none { it.label == selectedLabel }) return RecognitionOutcome.InvalidLabel(selectedLabel)
        return RecognitionOutcome.Simulated(
            SimulationResult(
                mode = "SIMULATED",
                kind = "OBJECT",
                label = selectedLabel,
                // Linked learning content from the (read-only) server config, when the label has one.
                content = config.objectLabels.firstOrNull { it.label == selectedLabel }?.content,
                disclaimer = SIMULATION_DISCLAIMER,
                eventRecorded = false,
            ),
        )
    }
}
