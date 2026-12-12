package com.metrostgo.app.domain.model

import java.time.Instant

/** Búsqueda de ruta reciente. */
data class RecentRoute(val originId: String, val destinationId: String, val searchedAt: Instant)
