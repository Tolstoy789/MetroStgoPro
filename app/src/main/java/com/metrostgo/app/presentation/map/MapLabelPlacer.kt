package com.metrostgo.app.presentation.map

/** Lado de la estación en que se escribe su nombre. */
enum class LabelSide { RIGHT, LEFT, ABOVE, BELOW }

/** Rectángulo alineado a los ejes, en píxeles. */
data class LabelBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun overlaps(other: LabelBox): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom
}

/**
 * Nombre que se quiere ubicar junto a una estación.
 *
 * @property x posición de la estación.
 * @property y posición de la estación.
 * @property gap distancia entre el centro de la estación y el borde del texto.
 * @property forced true para nombres que deben verse siempre (ruta, estación seleccionada):
 *   si no hay lado libre se ponen igual a la derecha.
 */
data class LabelRequest(
    val key: String,
    val x: Float,
    val y: Float,
    val gap: Float,
    val width: Float,
    val height: Float,
    val forced: Boolean = false,
)

/**
 * Ubica nombres de estación sin que se pisen entre sí ni tapen otras estaciones.
 *
 * Algoritmo voraz: recorre los pedidos en orden de prioridad y a cada uno le da el primer lado
 * libre (derecha, izquierda, arriba, abajo). Un nombre sin lado libre se omite, salvo que sea
 * [LabelRequest.forced]. No depende de Android, así que se puede probar en la JVM.
 */
object MapLabelPlacer {

    private val sidesInOrder = LabelSide.entries

    fun boxFor(request: LabelRequest, side: LabelSide): LabelBox = with(request) {
        when (side) {
            LabelSide.RIGHT -> LabelBox(x + gap, y - height / 2, x + gap + width, y + height / 2)
            LabelSide.LEFT -> LabelBox(x - gap - width, y - height / 2, x - gap, y + height / 2)
            LabelSide.ABOVE -> LabelBox(x - width / 2, y - gap - height, x + width / 2, y - gap)
            LabelSide.BELOW -> LabelBox(x - width / 2, y + gap, x + width / 2, y + gap + height)
        }
    }

    /**
     * @param requests nombres en orden de prioridad (el primero gana los choques).
     * @param obstacles estaciones dibujadas, que ningún nombre debe tapar.
     * @return lado elegido por clave; las claves omitidas no llevan nombre.
     */
    fun place(requests: List<LabelRequest>, obstacles: List<LabelBox>): Map<String, LabelSide> {
        val placed = ArrayList<LabelBox>(requests.size)
        val result = LinkedHashMap<String, LabelSide>(requests.size)
        for (request in requests) {
            val side = sidesInOrder.firstOrNull { side ->
                val box = boxFor(request, side)
                placed.none(box::overlaps) && obstacles.none(box::overlaps)
            } ?: if (request.forced) LabelSide.RIGHT else null
            if (side != null) {
                placed += boxFor(request, side)
                result[request.key] = side
            }
        }
        return result
    }
}
