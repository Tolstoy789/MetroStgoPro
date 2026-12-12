# MetroStgo Pro

App Android personal para el Metro de Santiago: mapa vectorial, rutas con Ruta Expresa, estación más cercana, tarifas y alerta de bajada. Funciona sin conexión.

## Stack
Kotlin 2.5 · Jetpack Compose (Material 3, BOM 2026.12.00) · MVVM + Clean Architecture · Hilt 2.61 · Room 2.8 · DataStore 1.3 · Play Services Location 21.4 · AGP 9.5.3 · Gradle 9.6.0 · minSdk 26 · compile/targetSdk 37.

## Estructura (`com.metrostgo.app`)
```
MetroStgoApp.kt / MainActivity.kt   Hilt + splash (ícono Túnel animado)
di/                                 Módulos Hilt
domain/
  model/                            Station, MetroLine, ExpressType, RouteResult, RouteSegment, …
  repository/                       Interfaces (MetroNetworkRepository)
  usecase/                          (paso 3) rutas, cercanía, tarifas
data/
  catalog/                          Catálogo offline de líneas y estaciones
  repository/                       Implementaciones
  local/                            (pasos siguientes) Room + DataStore
  location/                         (paso 4) FusedLocationProviderClient
presentation/
  theme/                            Material 3 claro/oscuro
  home/                             Pantalla provisoria de líneas
  map/ route/ nearby/ station/ fare/ (pasos siguientes)
```

## Datos
- 126 estaciones en servicio (L1, L2 hasta Hospital El Pino, L3 hasta Plaza Quilicura, L4, L4A, L5, L6) con coordenadas de Wikidata.
- Ruta Expresa real de L2, L4 y L5 (horario punta L-V 06:00–09:00 y 18:00–21:00). L5 incluye el cambio vigente desde el 14-dic-2026. El tramo L2 La Cisterna–Hospital El Pino no tiene expresa.
- L7, L8 y L9 como líneas futuras, con ubicaciones aproximadas.

## Tests
`./gradlew :app:testDebugUnitTest` valida la integridad del catálogo.
