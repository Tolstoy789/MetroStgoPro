# MetroStgo Pro

App Android personal para el Metro de Santiago: mapa vectorial, rutas con Ruta Expresa, estación más cercana, ficha de estación, mejor vagón, tarifas, alerta de bajada y preguntas en lenguaje natural con IA en el teléfono. Funciona sin conexión.

## Stack
Kotlin 2.5 · Jetpack Compose (Material 3, BOM 2026.12.00) · MVVM + Clean Architecture · Hilt 2.61 · Room 2.8 · DataStore 1.3 · Play Services Location 21.4 · Navigation Compose 2.10 (rutas tipadas) · ML Kit GenAI Prompt API 1.0.0 (Gemini Nano) · LiteRT-LM 0.20.1 (Gemma propio) · AGP 9.5.3 · Gradle 9.6.0 · minSdk 26 · compile/targetSdk 37.

## Estructura (`com.metrostgo.app`)
```
MetroStgoApp.kt / MainActivity.kt   Hilt, splash (ícono Túnel) y tema claro/oscuro
di/                                 RepositoryModule (binds), StorageModule (Room, DataStore, Fused), DataPackModule
alert/                              AlightingAlertService (servicio en primer plano), controlador, sensor y registro de prueba
quickaccess/                        Atajos de ruta del ícono y widget "Estación más cercana"
domain/
  model/                            Station, MetroLine, ExpressType, RouteResult, RouteSegment, Fare…, StationInfo…, Timetable
  routing/                          MetroGraph, RouteEngine (A*/Dijkstra), TravelTimes y NetworkCosts (horario oficial),
                                    TravelTimeModel (respaldo por distancia), ExpressSchedule
  motion/                           StopDetector (llegadas y partidas con el acelerómetro), TripProgress
  fare/                             FareCalculator (tramos punta/valle/bajo y perfiles)
  assistant/                        StationMatcher (búsqueda tolerante), RuleBasedTripParser (preguntas sin IA)
  usecase/                          FindRoute, GetBestCar, FindNearestStations, CalculateFare,
                                    GetStationDetail, BuildAlightingAlertPlan, InterpretTripQuestion
  repository/                       Interfaces (red, preferencias, favoritos, mejor vagón, ubicación, alerta)
data/
  catalog/                          Catálogo offline de líneas, estaciones, feriados, servicios y horario oficial
  pack/                             Paquete de datos: formato JSON validado, descarga y respaldo local
  repository/                       Repositorios sobre los datos vigentes (red, feriados, servicios)
  local/                            Room (favoritas, recientes, mejor vagón) + DataStore (preferencias)
  location/                         FusedLocationRepository
  ai/                               GeminiNanoAssistant (ML Kit/AICore), LiteRtGemmaAssistant (.litertlm propio),
                                    CombinedAssistant (elige motor) y TripPrompt (instrucción y lectura del JSON)
tools/gtfs/                         Script (Node, sin dependencias) que resume el GTFS de DTPM en MetroTimetableCatalog
presentation/
  navigation/                       MetroApp (barra inferior), destinos tipados y LaunchRequest (atajos/widget)
  map/                              MetroMap (Canvas: zoom, pan, toque, ruta resaltada, futuras punteadas)
  route/ nearby/ station/ fare/ settings/ components/ theme/
```

## Preguntas con IA en el teléfono
En Ruta se puede escribir o dictar "¿cómo llego a La Moneda desde Pajaritos sin tanto transbordo?". Gemini Nano (ML Kit GenAI Prompt API, administrado por AICore: no pesa en el APK y funciona sin internet) solo traduce la pregunta a JSON con origen, destino y preferencias; cada nombre se valida contra la red con `StationMatcher`, así que el modelo no puede inventar estaciones, y la ruta la sigue calculando `RouteEngine`. Si Gemini Nano no está, se puede cargar en Ajustes un modelo Gemma propio en formato .litertlm (LiteRT-LM, GPU con respaldo en CPU; la app lo copia a su memoria interna y lo libera tras 3 min sin uso). Sin ninguno de los dos (o si responden algo ilegible) `RuleBasedTripParser` interpreta la pregunta con reglas. El selector de estaciones usa la misma búsqueda tolerante (tildes, errores de tipeo, apodos como "usach" o "plaza italia").

## Cómo funciona la Ruta Expresa
El grafo tiene, para L2, L4 y L5 en horario punta, dos capas: trenes Rojos (paran en Rojas y Comunes) y Verdes (Verdes y Comunes). Un tren expreso ahorra, por cada estación que pasa sin detenerse, lo que mide el GTFS (L2 30 s, L4 29 s, L5 27 s). Cambiar de capa solo es posible en una estación Común y cuesta la espera del tren de la otra ruta (un intervalo entero, porque sirve uno de cada dos). Cambiar de línea cuesta la caminata de andén a andén más la espera del próximo tren. Encima de eso, `transferPenaltyMinutes` y `expressTrainChangePenaltyMinutes` son una preferencia (Ajustes: "Preferencia por menos combinaciones") que solo pesa al elegir la ruta y no se suma al tiempo estimado. A* usa como heurística la distancia en línea recta a 120 km/h, más rápido que cualquier tramo del horario (hay un test que lo revisa en todos los pares de estaciones), así que da el mismo resultado que Dijkstra.

Horario de expresa: lunes a viernes 06:00–09:00 y 18:00–21:00, o manual (Siempre / Desactivada).

## Datos
- 126 estaciones en servicio (L1, L2 hasta Hospital El Pino, L3 hasta Plaza Quilicura, L4, L4A, L5, L6) con coordenadas de Wikidata.
- Ruta Expresa real de L2, L4 y L5. L5 incluye el cambio vigente desde el 14-dic-2026. La extensión de L2 también tiene expresa, según el GTFS: El Bosque Roja, Observatorio Verde, Copa Lo Martínez Roja y Hospital El Pino Común.
- Horario oficial del GTFS de DTPM (ver "Horarios oficiales"): tiempo de cada tramo, frecuencias, caminata en las 17 combinaciones y primer/último tren por estación y sentido.
- Tarifas (metro.cl, desde feb-2026): Adulto punta $895 / valle $815 / bajo $735; TNE $260; escolar básica $0; Adulto Mayor TAM $260, bip! Adulto Mayor $390. Sábado, domingo y festivos: valle.
- Horario de la red: L-V 06:00–23:00, sábado 06:30–23:00, domingo y festivos 07:30–23:00.
- L7, L8 y L9 como líneas futuras punteadas, con ubicaciones aproximadas.
- Feriados nacionales dic-2026 a dic-2027 (`ChileanHolidaysCatalog`): sin Ruta Expresa, tarifa valle y horario de domingo. Los del año siguiente pueden llegar con el paquete de datos.

## Operación
- **Avisos de ruta:** Metro cerrado (con la apertura y el primer tren desde tu estación), último tren (compara la hora en que llegas a cada andén con el último tren de esa línea y sentido: "sal a más tardar a las…" si sobran 15 min o menos, "podrías no alcanzar…" si ya pasó) y feriado sin Ruta Expresa. Sin horario oficial se usa el cierre general de la red (23:00).
- **Tiempo de viaje:** cuenta desde que llegas al andén: espera media del primer tren (medio intervalo según la hora), tramos y detenciones del horario oficial, y en cada combinación caminata más espera.
- **Alerta de bajada:** wake lock parcial solo durante el viaje (sin él el temporizador se atrasa con la pantalla apagada), viaje guardado para retomarse si Android mata el proceso, y aviso antes de partir si las notificaciones o el canal "Alerta de bajada" están desactivados. Sus tiempos usan el horario oficial un 10 % más rápido, para que un error adelante el aviso en vez de atrasarlo.
- **Detección de paradas (beta, se activa en Ajustes):** con el acelerómetro lineal reconoce cuando el tren frena y queda detenido, y cuando parte. Una llegada solo puede adelantar el aviso (si el tren va más rápido de lo estimado); la partida desde el origen descuenta la espera en el andén. Cada viaje deja un registro en `sensor-logs/ultimo-viaje.csv` (sin ubicación) que se puede compartir desde Ajustes para ajustar los umbrales.
- **Hora de salida:** "Salir ahora" o elegir día (hasta 6 días adelante) y hora; recalcula expresa, tarifa y avisos para ese momento. La alerta de bajada solo se activa con "Salir ahora".
- **Mapa en la ruta:** dentro de la lista se mueve con dos dedos (un dedo desplaza la pantalla) y tiene botón de pantalla completa con zoom.
- **Vista lineal:** en la pestaña Mapa, el selector Red / Lineal muestra cada línea como franja, igual que el diagrama de los trenes: número de línea, puntos rojo/verde/blanco de Ruta Expresa, combinaciones con el distintivo de la otra línea, conexiones intermodales y nombres inclinados. Tocar una estación abre su ficha. Al elegir Lineal la pantalla gira a horizontal; vuelve al elegir Red o salir del mapa.
- **Mapa esquemático:** por defecto las estaciones se dibujan en un diagrama con tramos a 45° y 90° (`schematic` en el catálogo, `sx`/`sy` en el paquete); en Ajustes se puede volver a las posiciones geográficas. Las posiciones salen de `tools/schematic/layout.py` (numpy + scipy) con el centro fijado a mano; un paquete con estaciones sin `sx`/`sy` se dibuja entero en vista geográfica.
- **Atajos y widget:** al mantener presionado el ícono aparecen las últimas rutas (abren la app con origen y destino listos). El widget muestra la última estación más cercana calculada y al tocarlo abre Cercanas, que la actualiza; no usa ubicación en segundo plano.
- **Datos actualizables:** al abrir la app (a lo más una vez al día, se puede apagar en Ajustes) se descarga `data/metro-pack.json` de la rama `main`. Trae la red completa, feriados, tarifas y el horario oficial; se valida entero antes de usarse y se aplica al instante. Sin conexión, con un archivo dañado o con datos inválidos se siguen usando los actuales; el APK siempre trae su propia copia.
- **Firma fija (opcional):** con los secrets `METRO_KEYSTORE_BASE64` y `METRO_KEYSTORE_PASSWORD` en GitHub, el CI firma debug y release con la misma llave, así cada APK se instala encima del anterior. Sin ellos, ambos se firman con la llave de depuración del CI, que cambia en cada ejecución: para instalar un APK de otra ejecución hay que desinstalar la app antes (se pierden favoritas, recientes y vagones guardados). El `versionCode` es el número de ejecución del CI.

### Datos provisorios (marcados en la app)
- Servicios por estación: solo algunas conexiones intermodales; bicicleteros Línea Cero, ascensores y Bibliometro sin verificar.
- Mejor vagón: estimación genérica (vagones centrales) hasta que guardes tu propio dato desde la pantalla de ruta.
- Respaldo sin horario oficial (un paquete de datos antiguo o una línea sin viajes en el GTFS): tiempos por distancia (50 km/h + 0,6 min por parada) y horario general de la red.

### Publicar datos nuevos
1. Edita `data/metro-pack.json` (una estación, una clasificación de Ruta Expresa, los feriados del año siguiente, una tarifa). El horario oficial va en `timetable`; para cambiarlo usa el script (ver abajo).
2. Sube `dataVersion` (forma `aaaammddnn`, por ejemplo `2027010501`).
3. Súbelo a `main`. El CI lo valida con los tests (`el paquete publicado es valido…`); un paquete inválido también se rechaza en el teléfono.

Si el cambio va además en los catálogos del código, sube `BundledData.VERSION` y regenera el archivo con `./gradlew :app:testDebugUnitTest -PwritePack`. Un test exige que el archivo nunca quede atrás de los datos embebidos.

## Horarios oficiales (GTFS de DTPM)
DTPM publica en dtpm.cl ("GTFS vigente") el programa de operación de toda la red, Metro incluido. La app trae resumido el `GTFS_20261114_v2.zip` (versión V171.20261114, rige desde el 14-nov-2026; su calendario llega al 31-dic-2026 y después se siguen usando estos horarios hasta que llegue uno nuevo). Solo se usan los viajes de Metro (route_type 1):
- **Tramos y detenciones:** mediana de los 11.528 viajes, por sentido. Un tren expreso ahorra lo que mide el GTFS por estación saltada.
- **Frecuencia por hora (06 a 22 h):** mediana de los intervalos en la estación con más trenes, promedio de los dos sentidos. La espera media es medio intervalo (uno entero si necesitas un tren Rojo o Verde en particular).
- **Primer y último tren con pasajeros** por estación y sentido, dentro del horario de la red. Lunes a viernes usa el servicio de lunes a jueves: el del viernes (servicio V) no marca el cierre de las estaciones a las 23:00, pero filtrado al horario de la red da lo mismo.
- **Combinaciones:** camino más corto por `pathways.txt` entre las zonas de embarque de un andén y el andén de la otra línea, sin ascensores ni torniquetes (mediana entre las zonas). La app lo alarga un 25 % y suma 45 s por bajar del tren y la fila en escaleras (entre 1 y 8 min).
- Particularidades de este GTFS: los domingos y festivos L1 no trae trenes con pasajeros en San Pablo ni Neptuno (no lo confirmamos en noticias; la ficha dice "Sin dato" y la ruta usa el horario general). La ventana expresa del GTFS parte algo antes que la oficial; la app mantiene 06:00–09:00 y 18:00–21:00.

**Actualizar con un GTFS nuevo:** baja el .zip vigente de dtpm.cl y corre `node tools/gtfs/metro-timetable.mjs GTFS_aaaammdd.zip` (Node 18 o más nuevo; `--check` solo compara). Reescribe `MetroTimetableCatalog.kt` y muestra notas para revisar (estaciones asociadas por cercanía, estaciones sin trenes, combinaciones sin camino). Después sube `BundledData.VERSION`, regenera el paquete con `./gradlew :app:testDebugUnitTest -PwritePack` y sube los cambios a `main`: los teléfonos lo reciben con el paquete de datos, sin reinstalar.

## Tests
`./gradlew :app:testDebugUnitTest` — 107 tests JVM: catálogo, motor de rutas (A* = Dijkstra, expresa Roja/Verde, cambio en estación Común, extensión L2, cambio L5), horario oficial (cobertura, tiempos de punta a punta, ahorro expreso, heurística admisible, esperas y caminatas, primer/último tren, validaciones), horario de expresa, tarifas, feriados, avisos de último tren y de cierre, estaciones cercanas, plan de alerta, paquete de datos (formato, validaciones, descarga, respaldo y ETag), detección de paradas con señales sintéticas y avance del viaje (la detección nunca atrasa el aviso). `node --test tools/gtfs/metro-timetable.test.mjs` prueba el script del GTFS con una red de juguete. GitHub Actions corre ambos y además `assembleDebug` y `assembleRelease` (R8) en cada push.
