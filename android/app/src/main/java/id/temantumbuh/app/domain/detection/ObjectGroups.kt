package id.temantumbuh.app.domain.detection

/**
 * Groups of the 80 COCO labels (TT-041) for the "Tebak Benda" start screen, so the parent sees exactly which
 * objects the model can name before starting. Display only: detection itself is unchanged (ADR 0020).
 */
internal enum class ObjectGroup { PEOPLE_ANIMALS, FOOD, KITCHEN, HOME, ELECTRONICS, TOYS_SPORTS, BAGS_CLOTHES, VEHICLES_STREET }

internal object ObjectGroups {
    private val byEnglish: Map<String, ObjectGroup> = buildMap {
        fun put(g: ObjectGroup, vararg names: String) = names.forEach { put(it, g) }
        put(ObjectGroup.PEOPLE_ANIMALS, "person", "bird", "cat", "dog", "horse", "sheep", "cow", "elephant", "bear", "zebra", "giraffe")
        put(ObjectGroup.FOOD, "banana", "apple", "sandwich", "orange", "broccoli", "carrot", "hot dog", "pizza", "donut", "cake")
        put(
            ObjectGroup.KITCHEN, "bottle", "wine glass", "cup", "fork", "knife", "spoon", "bowl", "microwave", "oven", "toaster", "sink",
            "refrigerator", "dining table",
        )
        put(
            ObjectGroup.HOME, "chair", "couch", "potted plant", "bed", "toilet", "book", "clock", "vase", "scissors", "teddy bear",
            "hair drier", "toothbrush", "umbrella",
        )
        put(ObjectGroup.ELECTRONICS, "tv", "laptop", "mouse", "remote", "keyboard", "cell phone")
        put(
            ObjectGroup.TOYS_SPORTS, "frisbee", "skis", "snowboard", "sports ball", "kite", "baseball bat", "baseball glove", "skateboard",
            "surfboard", "tennis racket",
        )
        put(ObjectGroup.BAGS_CLOTHES, "backpack", "handbag", "tie", "suitcase")
        put(
            ObjectGroup.VEHICLES_STREET, "bicycle", "car", "motorcycle", "airplane", "bus", "train", "truck", "boat", "traffic light",
            "fire hydrant", "stop sign", "parking meter", "bench",
        )
    }

    fun groupOf(label: CocoLabel): ObjectGroup? = byEnglish[label.english]

    /** Every label in its group, groups in enum order, labels in model order. */
    fun grouped(): List<Pair<ObjectGroup, List<CocoLabel>>> {
        val all = CocoLabels.all.groupBy { groupOf(it) }
        return ObjectGroup.entries.map { g -> g to all[g].orEmpty() }
    }
}
