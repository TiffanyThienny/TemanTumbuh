package id.temantumbuh.app.domain.detection

internal data class CocoLabel(
    val english: String,
    val indonesian: String,
    val plural: String = english + "s",
) {
    fun name(language: String, count: Int = 1): String = when {
        language != "en" -> indonesian
        count == 1 -> english
        else -> plural
    }
}

/** The 80 named classes in the bundled model's COCO metadata, in label-file order. */
internal object CocoLabels {
    private val labels = listOf(
        CocoLabel("person", "orang", "people"),
        CocoLabel("bicycle", "sepeda"),
        CocoLabel("car", "mobil"),
        CocoLabel("motorcycle", "sepeda motor"),
        CocoLabel("airplane", "pesawat"),
        CocoLabel("bus", "bus", "buses"),
        CocoLabel("train", "kereta"),
        CocoLabel("truck", "truk"),
        CocoLabel("boat", "perahu"),
        CocoLabel("traffic light", "lampu lalu lintas"),
        CocoLabel("fire hydrant", "hidran kebakaran"),
        CocoLabel("stop sign", "rambu berhenti"),
        CocoLabel("parking meter", "meteran parkir"),
        CocoLabel("bench", "bangku", "benches"),
        CocoLabel("bird", "burung"),
        CocoLabel("cat", "kucing"),
        CocoLabel("dog", "anjing"),
        CocoLabel("horse", "kuda"),
        CocoLabel("sheep", "domba", "sheep"),
        CocoLabel("cow", "sapi"),
        CocoLabel("elephant", "gajah"),
        CocoLabel("bear", "beruang"),
        CocoLabel("zebra", "zebra"),
        CocoLabel("giraffe", "jerapah"),
        CocoLabel("backpack", "ransel"),
        CocoLabel("umbrella", "payung"),
        CocoLabel("handbag", "tas tangan"),
        CocoLabel("tie", "dasi"),
        CocoLabel("suitcase", "koper"),
        CocoLabel("frisbee", "cakram frisbee"),
        CocoLabel("skis", "ski", "pairs of skis"),
        CocoLabel("snowboard", "papan seluncur salju"),
        CocoLabel("sports ball", "bola"),
        CocoLabel("kite", "layang-layang"),
        CocoLabel("baseball bat", "pemukul bisbol"),
        CocoLabel("baseball glove", "sarung tangan bisbol"),
        CocoLabel("skateboard", "papan luncur"),
        CocoLabel("surfboard", "papan selancar"),
        CocoLabel("tennis racket", "raket tenis"),
        CocoLabel("bottle", "botol"),
        CocoLabel("wine glass", "gelas berkaki", "wine glasses"),
        CocoLabel("cup", "cangkir"),
        CocoLabel("fork", "garpu"),
        CocoLabel("knife", "pisau", "knives"),
        CocoLabel("spoon", "sendok"),
        CocoLabel("bowl", "mangkuk"),
        CocoLabel("banana", "pisang"),
        CocoLabel("apple", "apel"),
        CocoLabel("sandwich", "roti lapis", "sandwiches"),
        CocoLabel("orange", "jeruk"),
        CocoLabel("broccoli", "brokoli", "broccoli crowns"),
        CocoLabel("carrot", "wortel"),
        CocoLabel("hot dog", "roti sosis"),
        CocoLabel("pizza", "piza"),
        CocoLabel("donut", "donat"),
        CocoLabel("cake", "kue"),
        CocoLabel("chair", "kursi"),
        CocoLabel("couch", "sofa", "couches"),
        CocoLabel("potted plant", "tanaman pot"),
        CocoLabel("bed", "tempat tidur"),
        CocoLabel("dining table", "meja makan"),
        CocoLabel("toilet", "kloset"),
        CocoLabel("tv", "televisi"),
        CocoLabel("laptop", "laptop"),
        CocoLabel("mouse", "tetikus", "computer mice"),
        CocoLabel("remote", "remot"),
        CocoLabel("keyboard", "papan ketik"),
        CocoLabel("cell phone", "ponsel"),
        CocoLabel("microwave", "oven gelombang mikro"),
        CocoLabel("oven", "oven"),
        CocoLabel("toaster", "pemanggang roti"),
        CocoLabel("sink", "bak cuci"),
        CocoLabel("refrigerator", "kulkas"),
        CocoLabel("book", "buku"),
        CocoLabel("clock", "jam"),
        CocoLabel("vase", "vas"),
        CocoLabel("scissors", "gunting", "pairs of scissors"),
        CocoLabel("teddy bear", "boneka beruang"),
        CocoLabel("hair drier", "pengering rambut"),
        CocoLabel("toothbrush", "sikat gigi", "toothbrushes"),
    )
    private val byEnglish = labels.associateBy(CocoLabel::english)

    fun find(categoryName: String): CocoLabel? = byEnglish[categoryName]

    fun inModelOrder(counts: Map<CocoLabel, Int>): List<Pair<CocoLabel, Int>> =
        labels.mapNotNull { label -> counts[label]?.let { label to it } }
}

internal class StableObjectAnnouncement(
    private val stableForMs: Long = 1_000,
    private val maxFrameGapMs: Long = 1_500,
) {
    private var candidate: Map<CocoLabel, Int> = emptyMap()
    private var candidateSinceMs = 0L
    private var previousFrameMs: Long? = null
    private var lastSpoken: Map<CocoLabel, Int> = emptyMap()
    var pending: Map<CocoLabel, Int>? = null
        private set

    fun observe(counts: Map<CocoLabel, Int>, timeMs: Long) {
        val previousTime = previousFrameMs
        if (previousTime == null || timeMs < previousTime || timeMs - previousTime > maxFrameGapMs ||
            counts != candidate
        ) {
            candidate = counts
            candidateSinceMs = timeMs
        }
        previousFrameMs = timeMs
        pending = candidate.takeIf { it != lastSpoken && timeMs - candidateSinceMs >= stableForMs }
    }

    fun spoken(counts: Map<CocoLabel, Int>) {
        lastSpoken = counts
        pending = null
    }
}

private val indonesianNumbers = listOf(
    "nol", "satu", "dua", "tiga", "empat", "lima", "enam", "tujuh", "delapan", "sembilan",
    "sepuluh", "sebelas", "dua belas", "tiga belas", "empat belas", "lima belas", "enam belas",
    "tujuh belas", "delapan belas", "sembilan belas", "dua puluh",
)
private val englishNumbers = listOf(
    "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
    "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen",
    "nineteen", "twenty",
)

internal fun objectAnnouncement(counts: Map<CocoLabel, Int>, language: String): String {
    val english = language == "en"
    if (counts.isEmpty()) return if (english) "No objects detected." else "Tidak ada benda terdeteksi."
    val numbers = if (english) englishNumbers else indonesianNumbers
    val phrases = CocoLabels.inModelOrder(counts).map { (label, count) ->
        val number = numbers.getOrNull(count) ?: count.toString()
        "$number ${label.name(language, count)}"
    }
    val conjunction = if (english) " and " else " dan "
    val description = if (phrases.size == 1) phrases.single()
        else phrases.dropLast(1).joinToString(", ") + conjunction + phrases.last()
    return if (english) "Detected $description." else "Terdeteksi $description."
}
