[English](README.md) | [简体中文](README.zh.md) | [日本語](README.ja.md) | **Español** | [Latina](README.la.md)

# Kioku Ledger · 記憶の水面

Kioku Ledger es un libro de cuentas Android que prioriza lo local y aplica una
**partida doble estricta**. La interfaz está escrita en Kotlin con vistas hechas a
mano — **sin Gradle, sin AndroidX, sin Compose** — y toda la aplicación se compila
mediante un proceso pequeño y transparente con `build.sh` / `build.ps1`.

- Probado en: OnePlus 15T (PLZ110) / Android 16
- Android 8.0+ (`minSdk 26`, `targetSdk 36`) · paquete `com.kiokunominamo.ledger`
- Todos los asientos están cuadrados; el libro, los informes, las importaciones y
  las exportaciones CSV comparten un único modelo contable
- Funciona sin conexión por defecto: solo se accede a la red cuando configuras la
  sincronización WebDAV o solicitas la actualización de tipos de cambio
- Interfaz en chino / inglés / japonés / español (más un huevo de Pascua en latín),
  sistema de diseño M3 Expressive propio

![minSdk](https://img.shields.io/badge/minSdk-26-3DDC84)
![targetSdk](https://img.shields.io/badge/targetSdk-36-3DDC84)
![kotlin](https://img.shields.io/badge/kotlin-2.x-7F52FF)
![version](https://img.shields.io/badge/latest%20tag-3.95-6750A4)
![license](https://img.shields.io/badge/license-MIT-2EA44F)

> **La `main` actual** incluye el modelo de tarjetas de crédito de esquema 18 aún sin
> publicar, las correcciones de la primera sincronización WebDAV, la compatibilidad con
> el gesto de volver predictivo, la interfaz completa en español, la importación
> experimental de facturas con IA sin conexión y la documentación
> multilingüe renovada. La última versión etiquetada es la **v3.95** (versionCode 109,
> esquema 17). Consulta [CHANGELOG.md](CHANGELOG.md).

## Funciones

| Capacidad | Qué hace |
| :--- | :--- |
| Contabilidad por partida doble | Asientos de gasto, ingreso, transferencia, saldo inicial, reembolso y comisión; validación estricta del cuadre y un asiento de anulación que solo se añade para las eliminaciones |
| Cuentas y categorías | Grupos de cuentas: normales / tarjeta de crédito / por cobrar / por pagar / otros, árbol de categorías personalizado con un nivel de subcategorías, reordenar y ocultar, moneda por cuenta |
| Tarjetas de crédito (esquema 18, sin publicar) | `Credit card` es un grupo de medios de pago con una dirección de crédito fija; el lado que ocupa en los estados financieros se deriva del saldo de cada cuenta: la deuda es un pasivo y el pago en exceso, un activo |
| Asientos divididos | Divide un formulario sencillo en varias líneas; cuenta, importe, debe/haber, moneda y tipo de cambio por línea; comprobación del cuadre en tiempo real. Al volver atrás desde una división se regresa al borrador original de una sola línea |
| Inicio y calendario | Gasto mensual destacado, ingresos, saldo, presupuestos por categoría, calendario mensual desplegable con importes netos diarios, selección del día y asientos recientes |
| Búsqueda y filtros | Página de búsqueda dedicada: notas (incluidas las de descuento / reembolso) y condiciones AND repetibles para fecha, tipo, cuenta, categoría, proyecto, comercio, etiquetas e importe; los resultados abarcan todos los meses y permiten abrir cualquier asiento |
| Estadísticas | Mes / semana / año / intervalo personalizado; gráficos de categorías, tendencia, Sankey, cuerdas, mapa de calor y barras radiales; cada gráfico y su leyenda permiten profundizar hasta los asientos correspondientes |
| Informes | Patrimonio neto, balance de sumas y saldos, comprobaciones de la ecuación contable, saldos por tipo de cuenta y moneda, flujo completo de asientos y papelera de reciclaje |
| Presupuestos y recurrencias | Presupuestos mensuales por categoría; reglas mensuales / semanales / quincenales / anuales / por día laborable (festivos de China), pausa, número de cuotas y contabilización de los períodos atrasados |
| Importación y exportación | Paquete CSV sin pérdidas de Kioku (`.zip`), CSV compatible con Sprouts, CSV de Alipay y XLSX de WeChat con vista previa editable, asignación de cuentas, deduplicación y copia de seguridad previa a la importación |
| Importación de facturas con IA (experimental) | Copia un prompt con el contexto local que elijas para un modelo externo y trae su JSON mediante compartir, portapapeles o un archivo `.json` / `.txt`. Validación estricta fila a fila y vista previa: las filas válidas se ajustan y se importan en una transacción; las rechazadas muestran el motivo y abren `New record` con los campos válidos precargados. Solo moneda base, sin crear entidades automáticamente |
| Copias de seguridad y WebDAV | Instantáneas locales con vista previa / restauración; sincronización WebDAV de archivos JSON completos con marcas de borrado de 90 días, creación de directorios superiores con MKCOL reintentable y sin sobrescritura ciega de datos remotos incompatibles |
| Apariencia | Siete semillas de tema, color dinámico de Material You, modos claro / oscuro / seguir al sistema y superficies oscuras AMOLED; preferencias locales en el dispositivo |
| Widget de pantalla de inicio | Widget de 3×2 de gasto mensual + progreso del presupuesto que sigue el tema, el modo de color y el idioma de la aplicación |
| Navegación de Android | Volver predictivo (`OnBackInvokedDispatcher`) y una política común: hojas → diálogos → teclado integrado → de dividido a una sola línea → editor → panel/página secundaria → Inicio → salir |
| Diseño y accesibilidad | Sistema de diseño M3 Expressive forzado, movimiento de resorte, áreas táctiles grandes, descripciones de contenido para los controles principales y fuentes escalables |
| Localización | 简体中文 / English / 日本語 / Español y un huevo de Pascua en latín; sigue el idioma del sistema o se puede elegir en Ajustes |

## Inicio rápido

```bash
git clone --recurse-submodules https://github.com/kioku-no-minamo/kioku-ledger.git
cd kioku-ledger

./build.ps1       # Windows
# or
./build.sh        # Termux / Android device

adb install -r KiokuLedger-3.95.apk
```

El núcleo de diseño reside en el submódulo
[kioku-design](https://github.com/kioku-no-minamo/kioku-design) (`shared/`, actualmente
v0.1.1). Un clon nuevo debe incluirlo; un clon existente puede ejecutar
`git submodule update --init --recursive`.

Las cadenas de herramientas de compilación, los comandos de prueba y las notas de Termux
están en [docs/BUILDING.md](docs/BUILDING.md). No hay bibliotecas de terceros en tiempo
de ejecución ni descargas de Gradle.

## Documentación

El índice completo está en [docs/README.md](docs/README.md). Los documentos principales
están escritos actualmente en chino simplificado.

| Documento | Contenido |
| :--- | :--- |
| [docs/HANDOFF.md](docs/HANDOFF.md) | Estado actual de la ingeniería, arquitectura, invariantes contables, mapa de módulos y escollos |
| [docs/BUILDING.md](docs/BUILDING.md) | Compilación en Windows / Termux, requisitos de la cadena de herramientas, firma del APK, pruebas y despliegue en el dispositivo |
| [docs/DATA_AND_PRIVACY.md](docs/DATA_AND_PRIVACY.md) | Esquema 18, modelo de tarjetas de crédito, reglas de partida doble, importación / exportación, WebDAV, privacidad y limitaciones |
| [docs/AI_IMPORT.md](docs/AI_IMPORT.md) | Importación experimental de facturas con IA sin conexión: creación de prompt, protocolo JSON estricto, validación por fila, vista previa, completado manual y límites |
| [docs/READING_TABLES.md](docs/READING_TABLES.md) | Tablas de lectura de pinyin / romaji sin conexión que usa la búsqueda por dimensiones, con fuentes y licencias |
| [CHANGELOG.md](CHANGELOG.md) | Historial de versiones y el trabajo sin publicar sobre esquema 18 / WebDAV / tecla Atrás / español |
| [shared/docs/M3E_NOTES.md](shared/docs/M3E_NOTES.md) | La especificación de diseño compartida de M3 Expressive |
| [shared/docs/COPY_STYLE.md](shared/docs/COPY_STYLE.md) | Estilo de redacción de la interfaz |

## Estructura del proyecto

```text
kioku-ledger/
├── README*.md                 Índice en inglés + traducciones a 中文 / 日本語 / Español / Latina
├── LICENSE                    MIT — se aplica al código propio de Kioku Ledger
├── legal/                     Solo textos de licencias de terceros (Apache-2.0, OFL-1.1)
├── THIRD_PARTY_NOTICES.md     Atribución y modificaciones por componente
├── CHANGELOG.md               Historial completo de versiones
├── build.sh / build.ps1       Compilación de APK sin Gradle
├── deploy.ps1                 Ayudante local de compilación / instalación / lanzamiento
├── shared/                    submódulo git → kioku-design v0.1.1 (núcleo de diseño en Kotlin puro + docs)
├── docs/                      Manual actual, guía de compilación, notas de datos y privacidad, tablas de lectura
├── tools/                     Pruebas JVM puras, guardas de i18n / M3E / fuentes, subconjuntos de fuentes, descarga de iconos, servidor WebDAV de desarrollo
├── preview/                   Vistas previas del icono de lanzador de Kioku Drop
├── shots/                     Capturas de referencia para la verificación reciente de la interfaz
└── app/src/main/
    ├── AndroidManifest.xml
    ├── java/com/kiokunominamo/ledger/    App de una sola Activity: MainActivity + clases de vistas/páginas
    └── res/                              Recursos M3 hechos a mano, fuentes, iconos vectoriales, widget, avisos
```

## Historial de cambios

Versiones recientes; el historial completo y las notas detalladas de verificación están
en [CHANGELOG.md](CHANGELOG.md).

| Versión | Novedades |
| :--- | :--- |
| main (sin publicar) | **Modelo de tarjetas de crédito de esquema 18**, correcciones de la primera sincronización WebDAV, volver predictivo de Android, **interfaz en español**, README multilingües, limpieza de metadatos de documentación / licencias |
| 3.95 | Núcleo de diseño extraído al submódulo `kioku-design`; sin cambios en la interfaz |
| 3.94 | Página de apariencia: 7 preajustes de tema, Dynamic Color, claro / oscuro / seguir al sistema, oscuro AMOLED |
| 3.93 | Cambio de nombre de Minamo Ledger → Kioku Ledger; nombres internos, bases de datos e identificadores de paquete actualizados |
| 3.92 | Paquete CSV sin pérdidas de Kioku + importación con vista previa de Sprouts / Alipay / WeChat; UID estables de esquema 17 |
| 3.91 | Intervalos temporales y tendencias adaptativas en estadísticas; profundización en gráficos; página de asientos coincidentes |

## Aviso de privacidad

- Kioku Ledger **funciona sin conexión por defecto**: sin anuncios, analíticas, telemetría
  ni SDK de rastreo. El único permiso del manifiesto es `INTERNET`, que se usa
  exclusivamente para la sincronización WebDAV que configuras y para obtener tipos de
  cambio cuando lo solicitas.
- Tu libro de cuentas permanece en el almacenamiento privado de la aplicación. Las
  credenciales y preferencias de WebDAV se guardan en las `SharedPreferences` privadas de
  la aplicación; la contraseña de WebDAV se almacena en texto plano en el dispositivo (sin
  cifrar), así que protege tu dispositivo y usa una contraseña específica para la
  aplicación.
- Las copias de seguridad y exportaciones locales solo se crean mediante una acción
  explícita y permanecen en el área de archivos privada de la aplicación o en la ubicación
  que elijas mediante el selector de archivos del sistema.
- La sincronización es de archivos JSON completos y no está cifrada de extremo a extremo.
  Usa un punto de conexión WebDAV HTTPS. En caso de conflicto gana la marca de tiempo más
  reciente; exporta antes una copia de seguridad si ambos lados han cambiado.

## Notas de desarrollo

Este proyecto fue diseñado por el autor e implementado con la ayuda de un asistente de
programación con IA.

- Arquitectura, reglas contables, lógica de decisiones, depuración y decisiones de
  lanzamiento: el autor
- Código, pruebas, documentación y refactorización: asistidos por IA, revisados y
  verificados por el autor
- La navegación principal, la sincronización WebDAV y la interfaz de tarjetas de crédito
  se han probado en un dispositivo real (OnePlus 15T / Android 16); las pruebas
  automatizadas cubren el resto

La IA es una herramienta; la responsabilidad sigue siendo humana. El autor es responsable
de la corrección y de la seguridad de los datos.

## Licencia

El **código propio y los recursos de marca** de Kioku Ledger se publican bajo la
[MIT License](LICENSE).

Los componentes de terceros conservan sus propias licencias y no están cubiertos por MIT:

- **Roboto** y **Material Symbols Rounded** — Licencia Apache 2.0
- **Noto Sans SC / Noto Sans JP** y **Noto Serif JP (subconjunto Kioku Mincho)** — Licencia SIL Open Font License 1.1
- **Datos de lectura de Kanjidic2 (EDRDG)** — CC BY-SA 4.0; **pinyin-data / jieba** — MIT, para las tablas de búsqueda de nombres sin conexión

Consulta [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) y [legal/](legal/) para ver los
textos completos y las notas de modificación. `legal/` contiene únicamente textos de
licencias de terceros; no es una licencia del repositorio. Las tablas de lectura sin
conexión se documentan en [READING_TABLES.md](docs/READING_TABLES.md) con sus licencias
de origen.

---

*Última actualización: 2026-12-24 (main posterior a v3.95)*
