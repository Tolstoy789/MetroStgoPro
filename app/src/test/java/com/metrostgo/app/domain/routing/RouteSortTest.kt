package com.metrostgo.app.domain.routing

import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSegment
import com.metrostgo.app.domain.model.TransferReason
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class RouteSortTest {

    private val now = LocalDateTime.of(2026, 12, 21, 8, 12)

    private fun ride(line: LineId, from: String, to: String, minutes: Double) =
        RouteSegment.Ride(line, from, to, listOf(from, to), listOf(from, to), to, minutes)

    private fun transfer(at: String, from: LineId, to: LineId, walk: Double, wait: Double) =
        RouteSegment.Transfer(at, from, to, TransferReason.LINE_CHANGE, walk + wait, walkMinutes = walk, waitMinutes = wait)

    // 29 min, 1 combinación, 1,4 min caminando.
    private val viaTobalaba = RouteResult(
        "vv", "em",
        listOf(ride(LineId.L4, "vv", "tob", 21.0), transfer("tob", LineId.L4, LineId.L1, 1.4, 1.0), ride(LineId.L1, "tob", "em", 5.6)),
        expressActive = true, calculatedAt = now,
    )

    // 32 min, 1 combinación, 1,0 min caminando.
    private val viaBaquedano = RouteResult(
        "vv", "em",
        listOf(ride(LineId.L5, "vv", "baq", 20.0), transfer("baq", LineId.L5, LineId.L1, 1.0, 1.0), ride(LineId.L1, "baq", "em", 10.0)),
        expressActive = true, calculatedAt = now,
    )

    // 38 min, 2 combinaciones, 4,4 min caminando.
    private val viaNuble = RouteResult(
        "vv", "em",
        listOf(
            ride(LineId.L5, "vv", "nub", 15.0), transfer("nub", LineId.L5, LineId.L6, 2.2, 2.0),
            ride(LineId.L6, "nub", "ll", 8.0), transfer("ll", LineId.L6, LineId.L1, 2.2, 1.0), ride(LineId.L1, "ll", "em", 7.6),
        ),
        expressActive = true, calculatedAt = now,
    )

    private val all = listOf(viaNuble, viaBaquedano, viaTobalaba)

    @Test
    fun `cada orden pone primero la ruta que corresponde`() {
        assertEquals(listOf(viaTobalaba, viaBaquedano, viaNuble), RouteSort.FASTEST.sort(all))
        assertEquals(listOf(viaTobalaba, viaBaquedano, viaNuble), RouteSort.FEWER_TRANSFERS.sort(all))
        assertEquals(listOf(viaBaquedano, viaTobalaba, viaNuble), RouteSort.LESS_WALKING.sort(all))
    }

    @Test
    fun `las ventajas solo aparecen si otra ruta es peor`() {
        assertEquals(listOf(RouteSort.FASTEST), RouteSort.advantages(viaTobalaba, all).filter { it != RouteSort.FEWER_TRANSFERS })
        assertEquals(listOf(RouteSort.FEWER_TRANSFERS, RouteSort.LESS_WALKING), RouteSort.advantages(viaBaquedano, all))
        assertEquals(emptyList<RouteSort>(), RouteSort.advantages(viaNuble, all))
        assertEquals(emptyList<RouteSort>(), RouteSort.advantages(viaTobalaba, listOf(viaTobalaba)))
    }
}
