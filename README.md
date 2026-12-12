# MetroStgo Pro

App Android personal para el Metro de Santiago: mapa vectorial, rutas con Ruta Expresa, estación más cercana, ficha de estación, mejor vagón, tarifas y alerta de bajada. Funciona sin conexión.

## Stack
Kotlin 2.5 · Jetpack Compose (Material 3, BOM 2026.12.00) · MVVM + Clean Architecture · Hilt 2.61 · Room 2.8 · DataStore 1.3 · Play Services Location 21.4 · Navigation Compose 2.10 (rutas tipadas) · AGP 9.5.3 · Gradle 9.6.0 · minSdk 26 · compile/targetSdk 37.

## Estructura (`com.metrostgo.app`)
```
MetroStgoApp.kt / MainActivity.kt   Hilt, splash (ícono Túnel) y tema claro/oscuro
di/                                 RepositoryModule (binds), StorageModule (Room, DataStore, Fused), DataPackModule
alert/                              AlightingAlertService (servicio en primer plano), controlador, sensor y registro de prueba
quickaccess/                        Atajos de ruta del ícono y widget "Estación más cercana"
domain/
  model/                            Station, MetroLine, ExpressType, RouteResult, RouteSegment, Fare…, StationInfo…
  routing/                          MetroGraph, RouteEngine (A*/Dijkstra), TravelTimeModel, ExpressSchedule
  motion/                           StopDetector (llegadas y partidas con el acelerómetro), TripProgress
  fare/                             FareCalculator (tramos punta/valle/bajo y perfiles)
  usecase/                          FindRoute, GetBestCar, FindNearestStations, CalculateFare,
                                    GetStationDetail, BuildAlightingAlertPlan
  repository/                       Interfaces (red, preferencias, favoritos, mejor vagón, ubicación, alerta)
data/
  catalog/                          Catálogo offline de líneas, estaciones, feriados y servicios
  pack/                             Paquete de datos: formato JSON validado, descarga y respaldo local
  repository/                       Repositorios sobre los datos vigentes (red, feriados, servicios)
  local/                            Room (favoritas, recientes, mejor vagón) + DataStore (preferencias)
  location/                         FusedLocationRepository
presentation/
  navigation/                       MetroApp (barra inferior), destinos tipados y LaunchRequest (atajos/widget)
  map/                              MetroMap (Canvas: zoom, pan, toque, ruta resaltada, futuras punteadas)
  route/ nearby/ station/ fare/ settings/ components/ theme/
```

## Cómo funciona la Ruta Expresa
El grafo tiene, para L2, L4 y L5 en horario punta, dos capas: trenes Rojos (paran en Rojas y Comunes) y Verdes (Verdes y Comunes). Cambiar de capa solo es posible en una estación Común y cuesta `expressTrainChangePenaltyMinutes`; cambiar de línea cuesta `transferPenaltyMinutes` (configurable en Ajustes). A* usa como heurística la distancia en línea recta a la velocidad crucero, que nunca sobreestima, así que da el mismo resultado que Dijkstra (hay un test que lo comprueba).

Horario de expresa: lunes a viernes 06:00–09:00 y 18:00–21:00, o manual (Siempre / Desactivada).

## Datos
- 126 estaciones en servicio (L1, L2 hasta Hospital El Pino, L3 hasta Plaza Quilicura, L4, L4A, L5, L6) con coordenadas de Wikidata.
- Ruta Expresa real de L2, L4 y L5. L5 incluye el cambio vigente desde el 14-dic-2026. El tramo L2 La Cisterna–Hospital El Pino no tiene expresa.
- Tarifas (metro.cl, desde feb-2026): Adulto punta $895 / valle $815 / bajo $735; TNE $260; escolar básica $0; Adulto Mayor TAM $260, bip! Adulto Mayor $390. Sábado, domingo y festivos: valle.
- Horario de la red: L-V 06:00–23:00, sábado 06:30–23:00, domingo y festivos 07:30–23:00.
- L7, L8 y L9 como líneas futuras punteadas, con ubicaciones aproximadas.
- Feriados nacionales dic-2026 a dic-2027 (`ChileanHolidaysCatalog`): sin Ruta Expresa, tarifa valle y horario de domingo. Los del año siguiente pueden llegar con el paquete de datos.

## Operación
- **Avisos de ruta:** Metro cerrado (con la próxima apertura), llegada después del cierre (23:00), combinaciones en la última media hora y feriado sin Ruta Expresa.
- **Alerta de bajada:** wake lock parcial solo durante el viaje (sin él el temporizador se atrasa con la pantalla apagada), viaje guardado para retomarse si Android mata el proceso, y aviso antes de partir si las notificaciones o el canal "Alerta de bajada" están desactivados. Sus tiempos usan un modelo un 10 % más rápido que el de la ruta, para que un error adelante el aviso en vez de atrasarlo.
- **Detección de paradas (beta, se activa en Ajustes):** con el acelerómetro lineal reconoce cuando el tren frena y queda detenido, y cuando parte. Una llegada solo puede adelantar el aviso (si el tren va más rápido de lo estimado); la partida desde el origen descuenta la espera en el andén. Cada viaje deja un registro en `sensor-logs/ultimo-viaje.csv` (sin ubicación) que se puede compartir desde Ajustes para ajustar los umbrales.
- **Hora de salida:** "Salir ahora" o elegir día (hasta 6 días adelante) y hora; recalcula expresa, tarifa y avisos para ese momento. La alerta de bajada solo se activa con "Salir ahora".
- **Mapa en la ruta:** dentro de la lista se mueve con dos dedos (un dedo desplaza la pantalla) y tiene botón de pantalla completa con zoom y grilla.
- **Atajos y widget:** al mantener presionado el ícono aparecen las últimas rutas (abren la app con origen y destino listos). El widget muestra la última estación más cercana calculada y al tocarlo abre Cercanas, que la actualiza; no usa ubicación en segundo plano.
- **Datos actualizables:** al abrir la app (a lo más una vez al día, se puede apagar en Ajustes) se descarga `data/metro-pack.json` de la rama `main`. Trae la red completa, feriados y tarifas; se valida entero antes de usarse y se aplica al instante. Sin conexión, con un archivo dañado o con datos inválidos se siguen usando los actuales; el APK siempre trae su propia copia.
- **Firma fija (opcional):** con los secrets `METRO_KEYSTORE_BASE64` y `METRO_KEYSTORE_PASSWORD` en GitHub, el CI firma debug y release con la misma llave, así cada APK se instala encima del anterior. El `versionCode` es el número de ejecución del CI.

### Datos provisorios (marcados en la app)
- Servicios por estación: solo algunas conexiones intermodales; bicicleteros Línea Cero, ascensores y Bibliometro sin verificar.
- Primer/último tren por estación: se usa el horario general de la red.
- Mejor vagón: estimación genérica (vagones centrales) hasta que guardes tu propio dato desde la pantalla de ruta.
- Tiempos de viaje: modelo por distancia (50 km/h + 0,6 min por parada), calibrado con L6 Cerrillos–Los Leones (~21 min) y L3 Los Libertadores–Fernando Castillo Velasco (~30 min); no son horarios oficiales.

### Publicar datos nuevos
1. Edita `data/metro-pack.json` (una estación, una clasificación de Ruta Expresa, los feriados del año siguiente, una tarifa).
2. Sube `dataVersion` (forma `aaaammddnn`, por ejemplo `2027010501`).
3. Súbelo a `main`. El CI lo valida con los tests (`el paquete publicado es valido…`); un paquete inválido también se rechaza en el teléfono.

Si el cambio va además en los catálogos del código, sube `BundledData.VERSION` y regenera el archivo con `./gradlew :app:testDebugUnitTest -PwritePack`. Un test exige que el archivo nunca quede atrás de los datos embebidos.

## Tests
`./gradlew :app:testDebugUnitTest` — 86 tests JVM: catálogo, motor de rutas (A* = Dijkstra, expresa Roja/Verde, cambio en estación Común, extensión L2, cambio L5), horario de expresa, tarifas, feriados, avisos de cierre, estaciones cercanas, plan de alerta, paquete de datos (formato, validaciones, descarga, respaldo y ETag), detección de paradas con señales sintéticas y avance del viaje (la detección nunca atrasa el aviso). GitHub Actions corre además `assembleDebug` y `assembleRelease` (R8) en cada push.
