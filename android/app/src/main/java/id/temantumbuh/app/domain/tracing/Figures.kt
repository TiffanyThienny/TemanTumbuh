package id.temantumbuh.app.domain.tracing

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Tracing figures (TT-037): original vector guides in the unit square. Letters and numbers follow the common
 * school stroke order (top to bottom, left to right). Capital letters only.
 */
object Figures {
    private fun fig(id: String, cat: TraceCategory, vararg strokes: List<P>, closed: Boolean = false) = Figure(id, cat, strokes.toList(), closed)
    private fun line(x1: Float, y1: Float, x2: Float, y2: Float) = stroke { m(x1, y1); l(x2, y2) }

    val LINES: List<Figure> = listOf(
        fig("line_horizontal", TraceCategory.LINES, line(0.15f, 0.5f, 0.85f, 0.5f)),
        fig("line_vertical", TraceCategory.LINES, line(0.5f, 0.15f, 0.5f, 0.85f)),
        fig("line_diagonal", TraceCategory.LINES, line(0.2f, 0.2f, 0.8f, 0.8f)),
        fig("line_zigzag", TraceCategory.LINES, stroke {
            m(0.12f, 0.6f); l(0.27f, 0.38f); l(0.42f, 0.6f); l(0.57f, 0.38f); l(0.72f, 0.6f); l(0.88f, 0.38f)
        }),
        fig("line_wave", TraceCategory.LINES, stroke {
            for (k in 0..60) {
                val x = 0.12f + 0.76f * k / 60
                m(x, 0.5f - 0.14f * sin(2 * PI * 2 * (k / 60.0)).toFloat())
            }
        }),
        fig("line_rainbow", TraceCategory.LINES, stroke { arc(0.5f, 0.68f, 0.34f, 0.4f, 180f, 180f) }),
        // TT-043: at least 10 drawings per level.
        fig("line_diagonal_up", TraceCategory.LINES, line(0.2f, 0.8f, 0.8f, 0.2f)),
        fig("line_steps", TraceCategory.LINES, stroke {
            m(0.15f, 0.78f); l(0.32f, 0.78f); l(0.32f, 0.6f); l(0.5f, 0.6f); l(0.5f, 0.42f); l(0.68f, 0.42f); l(0.68f, 0.24f); l(0.85f, 0.24f)
        }),
        fig("line_hills", TraceCategory.LINES, stroke {
            arc(0.25f, 0.62f, 0.12f, 0.2f, 180f, 180f); arc(0.49f, 0.62f, 0.12f, 0.2f, 180f, 180f); arc(0.73f, 0.62f, 0.12f, 0.2f, 180f, 180f)
        }),
        fig("line_lightning", TraceCategory.LINES, stroke { m(0.58f, 0.12f); l(0.36f, 0.5f); l(0.62f, 0.5f); l(0.42f, 0.88f) }),
    )

    val SHAPES: List<Figure> = listOf(
        fig("shape_circle", TraceCategory.SHAPES, stroke { arc(0.5f, 0.5f, 0.33f, 0.33f, -90f, 360f) }, closed = true),
        fig("shape_square", TraceCategory.SHAPES, stroke { m(0.2f, 0.2f); l(0.8f, 0.2f); l(0.8f, 0.8f); l(0.2f, 0.8f); l(0.2f, 0.2f) }, closed = true),
        fig("shape_triangle", TraceCategory.SHAPES, stroke { m(0.5f, 0.15f); l(0.85f, 0.8f); l(0.15f, 0.8f); l(0.5f, 0.15f) }, closed = true),
        fig("shape_star", TraceCategory.SHAPES, stroke {
            for (k in 0..5) {
                val a = Math.toRadians(-90.0 + k * 144.0)
                m(0.5f + 0.37f * cos(a).toFloat(), 0.54f + 0.37f * sin(a).toFloat())
            }
        }, closed = true),
        fig("shape_heart", TraceCategory.SHAPES, stroke {
            m(0.5f, 0.85f); l(0.201f, 0.44f)
            arc(0.34f, 0.36f, 0.16f, 0.16f, 150f, 190f)
            arc(0.66f, 0.36f, 0.16f, 0.16f, 200f, 190f)
            l(0.5f, 0.85f)
        }, closed = true),
        // TT-043: at least 10 drawings per level.
        fig("shape_rectangle", TraceCategory.SHAPES, stroke { m(0.12f, 0.3f); l(0.88f, 0.3f); l(0.88f, 0.7f); l(0.12f, 0.7f); l(0.12f, 0.3f) }, closed = true),
        fig("shape_oval", TraceCategory.SHAPES, stroke { arc(0.5f, 0.5f, 0.38f, 0.24f, -90f, 360f) }, closed = true),
        fig("shape_diamond", TraceCategory.SHAPES, stroke { m(0.5f, 0.12f); l(0.8f, 0.5f); l(0.5f, 0.88f); l(0.2f, 0.5f); l(0.5f, 0.12f) }, closed = true),
        fig("shape_semicircle", TraceCategory.SHAPES, stroke { arc(0.5f, 0.66f, 0.36f, 0.36f, 180f, 180f); l(0.14f, 0.66f) }, closed = true),
        fig("shape_pentagon", TraceCategory.SHAPES, stroke {
            for (k in 0..5) {
                val a = Math.toRadians(-90.0 + k * 72.0)
                m(0.5f + 0.36f * cos(a).toFloat(), 0.54f + 0.36f * sin(a).toFloat())
            }
        }, closed = true),
    )

    val NUMBERS: List<Figure> = listOf(
        fig("num_0", TraceCategory.NUMBERS, stroke { arc(0.5f, 0.5f, 0.24f, 0.35f, -90f, -360f) }),
        fig("num_1", TraceCategory.NUMBERS, stroke { m(0.36f, 0.3f); l(0.52f, 0.15f); l(0.52f, 0.85f) }),
        fig("num_2", TraceCategory.NUMBERS, stroke { arc(0.5f, 0.34f, 0.2f, 0.19f, -160f, 200f); l(0.28f, 0.85f); l(0.74f, 0.85f) }),
        fig("num_3", TraceCategory.NUMBERS, stroke { arc(0.5f, 0.32f, 0.18f, 0.18f, -150f, 240f); arc(0.5f, 0.675f, 0.19f, 0.185f, -90f, 240f) }),
        fig("num_4", TraceCategory.NUMBERS, stroke { m(0.58f, 0.15f); l(0.24f, 0.65f); l(0.8f, 0.65f) }, line(0.6f, 0.38f, 0.6f, 0.85f)),
        fig("num_5", TraceCategory.NUMBERS, stroke { m(0.38f, 0.15f); l(0.374f, 0.486f); arc(0.5f, 0.65f, 0.22f, 0.2f, -125f, 245f) }, line(0.38f, 0.15f, 0.72f, 0.15f)),
        fig("num_6", TraceCategory.NUMBERS, stroke { arc(0.5f, 0.5f, 0.24f, 0.35f, -70f, -160f); arc(0.5f, 0.66f, 0.18f, 0.19f, 145f, -360f) }),
        fig("num_7", TraceCategory.NUMBERS, stroke { m(0.25f, 0.15f); l(0.75f, 0.15f); l(0.42f, 0.85f) }),
        fig("num_8", TraceCategory.NUMBERS, stroke { arc(0.5f, 0.32f, 0.17f, 0.17f, 90f, -360f) }, stroke { arc(0.5f, 0.67f, 0.2f, 0.18f, -90f, 360f) }),
        fig("num_9", TraceCategory.NUMBERS, stroke { arc(0.5f, 0.35f, 0.2f, 0.2f, 0f, -360f) }, line(0.7f, 0.35f, 0.66f, 0.85f)),
    )

    val LETTERS: List<Figure> = listOf(
        fig("A", TraceCategory.LETTERS, line(0.5f, 0.15f, 0.22f, 0.85f), line(0.5f, 0.15f, 0.78f, 0.85f), line(0.33f, 0.58f, 0.67f, 0.58f)),
        fig("B", TraceCategory.LETTERS, line(0.3f, 0.15f, 0.3f, 0.85f),
            stroke { m(0.3f, 0.15f); l(0.52f, 0.15f); arc(0.52f, 0.315f, 0.165f, 0.165f, -90f, 180f); l(0.3f, 0.48f) },
            stroke { m(0.3f, 0.48f); l(0.55f, 0.48f); arc(0.55f, 0.665f, 0.185f, 0.185f, -90f, 180f); l(0.3f, 0.85f) }),
        fig("C", TraceCategory.LETTERS, stroke { arc(0.55f, 0.5f, 0.3f, 0.35f, -45f, -270f) }),
        fig("D", TraceCategory.LETTERS, line(0.3f, 0.15f, 0.3f, 0.85f),
            stroke { m(0.3f, 0.15f); l(0.42f, 0.15f); arc(0.42f, 0.5f, 0.3f, 0.35f, -90f, 180f); l(0.3f, 0.85f) }),
        fig("E", TraceCategory.LETTERS, line(0.3f, 0.15f, 0.3f, 0.85f), line(0.3f, 0.15f, 0.72f, 0.15f), line(0.3f, 0.5f, 0.65f, 0.5f), line(0.3f, 0.85f, 0.72f, 0.85f)),
        fig("F", TraceCategory.LETTERS, line(0.3f, 0.15f, 0.3f, 0.85f), line(0.3f, 0.15f, 0.72f, 0.15f), line(0.3f, 0.5f, 0.65f, 0.5f)),
        fig("G", TraceCategory.LETTERS, stroke { arc(0.52f, 0.5f, 0.3f, 0.35f, -45f, -315f); l(0.58f, 0.5f) }),
        fig("H", TraceCategory.LETTERS, line(0.28f, 0.15f, 0.28f, 0.85f), line(0.72f, 0.15f, 0.72f, 0.85f), line(0.28f, 0.5f, 0.72f, 0.5f)),
        fig("I", TraceCategory.LETTERS, line(0.5f, 0.15f, 0.5f, 0.85f), line(0.35f, 0.15f, 0.65f, 0.15f), line(0.35f, 0.85f, 0.65f, 0.85f)),
        fig("J", TraceCategory.LETTERS, stroke { m(0.65f, 0.15f); l(0.65f, 0.65f); arc(0.47f, 0.65f, 0.18f, 0.2f, 0f, 180f) }),
        fig("K", TraceCategory.LETTERS, line(0.3f, 0.15f, 0.3f, 0.85f), line(0.72f, 0.15f, 0.3f, 0.55f), line(0.42f, 0.45f, 0.74f, 0.85f)),
        fig("L", TraceCategory.LETTERS, stroke { m(0.32f, 0.15f); l(0.32f, 0.85f); l(0.72f, 0.85f) }),
        fig("M", TraceCategory.LETTERS, line(0.22f, 0.15f, 0.22f, 0.85f), stroke { m(0.22f, 0.15f); l(0.5f, 0.6f); l(0.78f, 0.15f) }, line(0.78f, 0.15f, 0.78f, 0.85f)),
        fig("N", TraceCategory.LETTERS, line(0.28f, 0.15f, 0.28f, 0.85f), line(0.28f, 0.15f, 0.72f, 0.85f), line(0.72f, 0.85f, 0.72f, 0.15f)),
        fig("O", TraceCategory.LETTERS, stroke { arc(0.5f, 0.5f, 0.3f, 0.35f, -90f, -360f) }),
        fig("P", TraceCategory.LETTERS, line(0.3f, 0.15f, 0.3f, 0.85f),
            stroke { m(0.3f, 0.15f); l(0.5f, 0.15f); arc(0.5f, 0.33f, 0.18f, 0.18f, -90f, 180f); l(0.3f, 0.51f) }),
        fig("Q", TraceCategory.LETTERS, stroke { arc(0.5f, 0.5f, 0.3f, 0.35f, -90f, -360f) }, line(0.58f, 0.68f, 0.8f, 0.9f)),
        fig("R", TraceCategory.LETTERS, line(0.3f, 0.15f, 0.3f, 0.85f),
            stroke { m(0.3f, 0.15f); l(0.5f, 0.15f); arc(0.5f, 0.33f, 0.18f, 0.18f, -90f, 180f); l(0.3f, 0.51f) },
            line(0.48f, 0.51f, 0.74f, 0.85f)),
        fig("S", TraceCategory.LETTERS, stroke { arc(0.5f, 0.32f, 0.2f, 0.17f, -30f, -240f); arc(0.5f, 0.67f, 0.22f, 0.18f, -90f, 240f) }),
        fig("T", TraceCategory.LETTERS, line(0.22f, 0.15f, 0.78f, 0.15f), line(0.5f, 0.15f, 0.5f, 0.85f)),
        fig("U", TraceCategory.LETTERS, stroke { m(0.28f, 0.15f); l(0.28f, 0.6f); arc(0.5f, 0.6f, 0.22f, 0.25f, 180f, -180f); l(0.72f, 0.15f) }),
        fig("V", TraceCategory.LETTERS, stroke { m(0.22f, 0.15f); l(0.5f, 0.85f); l(0.78f, 0.15f) }),
        fig("W", TraceCategory.LETTERS, stroke { m(0.14f, 0.15f); l(0.32f, 0.85f); l(0.5f, 0.4f); l(0.68f, 0.85f); l(0.86f, 0.15f) }),
        fig("X", TraceCategory.LETTERS, line(0.25f, 0.15f, 0.75f, 0.85f), line(0.75f, 0.15f, 0.25f, 0.85f)),
        fig("Y", TraceCategory.LETTERS, line(0.25f, 0.15f, 0.5f, 0.5f), line(0.75f, 0.15f, 0.5f, 0.5f), line(0.5f, 0.5f, 0.5f, 0.85f)),
        fig("Z", TraceCategory.LETTERS, stroke { m(0.25f, 0.15f); l(0.75f, 0.15f); l(0.25f, 0.85f); l(0.75f, 0.85f) }),
    )


    /** Level 5: small pictures made of several strokes (closed parts may be traced either way). */
    val PICTURES: List<Figure> = listOf(
        fig("pic_house", TraceCategory.PICTURES,
            stroke { m(0.25f, 0.45f); l(0.75f, 0.45f); l(0.75f, 0.85f); l(0.25f, 0.85f); l(0.25f, 0.45f) },
            stroke { m(0.18f, 0.48f); l(0.5f, 0.15f); l(0.82f, 0.48f) },
            stroke { m(0.44f, 0.85f); l(0.44f, 0.65f); l(0.56f, 0.65f); l(0.56f, 0.85f) },
            closed = true),
        fig("pic_sun", TraceCategory.PICTURES,
            stroke { arc(0.5f, 0.5f, 0.18f, 0.18f, -90f, 360f) },
            line(0.5f, 0.24f, 0.5f, 0.1f), line(0.76f, 0.5f, 0.9f, 0.5f), line(0.5f, 0.76f, 0.5f, 0.9f), line(0.24f, 0.5f, 0.1f, 0.5f),
            closed = true),
        fig("pic_fish", TraceCategory.PICTURES,
            stroke { arc(0.45f, 0.5f, 0.27f, 0.17f, 180f, 360f) },
            stroke { m(0.72f, 0.5f); l(0.88f, 0.34f); l(0.88f, 0.66f); l(0.72f, 0.5f) },
            closed = true),
        fig("pic_apple", TraceCategory.PICTURES,
            stroke { arc(0.5f, 0.6f, 0.27f, 0.26f, -70f, 320f) },
            line(0.5f, 0.34f, 0.53f, 0.17f),
            stroke { m(0.53f, 0.25f); l(0.68f, 0.17f); l(0.62f, 0.29f); l(0.53f, 0.25f) },
            closed = true),
        fig("pic_flower", TraceCategory.PICTURES,
            stroke { arc(0.5f, 0.4f, 0.08f, 0.08f, -90f, 360f) },
            stroke { arc(0.5f, 0.23f, 0.09f, 0.09f, 90f, 360f) },
            stroke { arc(0.67f, 0.4f, 0.09f, 0.09f, 180f, 360f) },
            stroke { arc(0.5f, 0.57f, 0.09f, 0.09f, -90f, 360f) },
            stroke { arc(0.33f, 0.4f, 0.09f, 0.09f, 0f, 360f) },
            line(0.5f, 0.66f, 0.5f, 0.92f),
            closed = true),
        fig("pic_boat", TraceCategory.PICTURES,
            stroke { m(0.15f, 0.62f); l(0.85f, 0.62f); l(0.72f, 0.8f); l(0.28f, 0.8f); l(0.15f, 0.62f) },
            line(0.5f, 0.62f, 0.5f, 0.15f),
            stroke { m(0.5f, 0.18f); l(0.78f, 0.54f); l(0.5f, 0.54f) },
            closed = true),
        // TT-043: at least 10 drawings per level.
        fig("pic_tree", TraceCategory.PICTURES,
            stroke { arc(0.5f, 0.37f, 0.26f, 0.23f, -90f, 360f) },
            stroke { m(0.44f, 0.6f); l(0.44f, 0.88f); l(0.56f, 0.88f); l(0.56f, 0.6f) },
            closed = true),
        fig("pic_balloon", TraceCategory.PICTURES,
            stroke { arc(0.5f, 0.38f, 0.22f, 0.26f, -90f, 360f) },
            stroke { m(0.5f, 0.64f); l(0.45f, 0.74f); l(0.55f, 0.83f); l(0.5f, 0.93f) },
            closed = true),
        fig("pic_icecream", TraceCategory.PICTURES,
            stroke { m(0.3f, 0.5f); l(0.7f, 0.5f); l(0.5f, 0.9f); l(0.3f, 0.5f) },
            stroke { arc(0.5f, 0.5f, 0.2f, 0.22f, 180f, 180f) },
            closed = true),
        fig("pic_kite", TraceCategory.PICTURES,
            stroke { m(0.5f, 0.1f); l(0.76f, 0.4f); l(0.5f, 0.7f); l(0.24f, 0.4f); l(0.5f, 0.1f) },
            stroke { m(0.5f, 0.7f); l(0.44f, 0.79f); l(0.56f, 0.86f); l(0.5f, 0.95f) },
            closed = true),
    )

    fun of(category: TraceCategory): List<Figure> = when (category) {
        TraceCategory.LINES -> LINES
        TraceCategory.SHAPES -> SHAPES
        TraceCategory.NUMBERS -> NUMBERS
        TraceCategory.LETTERS -> LETTERS
        TraceCategory.PICTURES -> PICTURES
    }

    val ALL: List<Figure> get() = LINES + SHAPES + NUMBERS + LETTERS + PICTURES
    fun byId(id: String): Figure? = ALL.firstOrNull { it.id == id }
}
