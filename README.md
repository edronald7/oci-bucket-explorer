<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/logos/horizontal-dark.png">
    <img src="assets/logos/horizontal-light.png" alt="OCI Bucket Explorer" width="520">
  </picture>
</p>

<p align="center">
  <a href="https://github.com/edronald7/oci-bucket-explorer/releases/latest"><img alt="Última versión" src="https://img.shields.io/github/v/release/edronald7/oci-bucket-explorer?label=versi%C3%B3n&color=E50909&cacheSeconds=3600"></a>
  <a href="LICENSE"><img alt="Licencia MIT" src="https://img.shields.io/badge/licencia-MIT-08283F"></a>
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-08283F">
  <img alt="macOS y Windows" src="https://img.shields.io/badge/macOS%20%7C%20Windows-08283F">
</p>

# OCI Bucket Explorer

Explorador de escritorio para buckets de **OCI Object Storage** usados como datalake. Está pensado para data engineers y analistas que ya tienen configurado `~/.oci/config`.

- **Navegación acotada:** se lista un solo nivel a la vez, aunque haya cientos de miles de carpetas.
- **Operaciones del lado del servidor:** copiar, mover, renombrar, eliminar y replicar buckets completos.
- **Vista previa** de parquet, CSV y texto con DuckDB.

![OCI Bucket Explorer: explorador de buckets](oci-bucket-explorer.png)

![Vista previa de un parquet con consulta SQL (DuckDB)](oci-bucket-explorer-data-view-sql.png)

## Descargas

Los binarios se publican en **[GitHub Releases](https://github.com/edronald7/oci-bucket-explorer/releases/latest)**: no se guardan en el repositorio, por su tamaño. Todos incluyen su propio Java 21, así que no hace falta instalarlo.

| Sistema | Archivo | Tipo |
|---|---|---|
| macOS · Apple Silicon (M1–M4) | [`OCI-Bucket-Explorer-1.1.0-macos-arm64.dmg`](https://github.com/edronald7/oci-bucket-explorer/releases/latest/download/OCI-Bucket-Explorer-1.1.0-macos-arm64.dmg) | Instalador `.dmg` |
| macOS · Intel | [`OCI-Bucket-Explorer-1.1.0-macos-x64.dmg`](https://github.com/edronald7/oci-bucket-explorer/releases/latest/download/OCI-Bucket-Explorer-1.1.0-macos-x64.dmg) | Instalador `.dmg` |
| Windows 10/11 · x64 | [`OCI-Bucket-Explorer-1.1.0-windows-x64.msi`](https://github.com/edronald7/oci-bucket-explorer/releases/latest/download/OCI-Bucket-Explorer-1.1.0-windows-x64.msi) | Instalador `.msi` (por usuario, sin permisos de administrador) |
| Windows 10/11 · x64 | [`OCI-Bucket-Explorer-1.1.0-windows-x64.zip`](https://github.com/edronald7/oci-bucket-explorer/releases/latest/download/OCI-Bucket-Explorer-1.1.0-windows-x64.zip) | Portable `.zip`, sin instalación |
| Cualquiera con Java 21 | `oci-bucket-explorer.jar` | `java -jar oci-bucket-explorer.jar` |

Junto a los binarios va `SHA256SUMS.txt` para verificar las descargas: `shasum -a 256 -c SHA256SUMS.txt`.

### Instalación

- **macOS:** abre el `.dmg` y arrastra la app a *Aplicaciones*. La app no está firmada con un certificado de Apple, así que la primera vez hay que hacer clic derecho → *Abrir* → *Abrir*. Si macOS dice que "está dañada", ejecuta `xattr -dr com.apple.quarantine "/Applications/OCI Bucket Explorer.app"`.
- **Windows (portable):** descomprime el `.zip` en una carpeta tuya, por ejemplo `C:\Users\<usuario>\Apps`, y abre `OCI Bucket Explorer.exe`. En el `.zip` generado desde macOS con `package-windows-portable.sh`, el lanzador es `OCI Bucket Explorer.bat`, y `Crear acceso directo.bat` añade un acceso directo con icono. Si aparece SmartScreen: *Más información* → *Ejecutar de todas formas* (el paquete no está firmado).
- **Windows (`.msi`):** instalación por usuario, sin permisos de administrador; crea la entrada en el menú Inicio y el acceso directo.

### Requisito: perfil de OCI

Necesitas un perfil válido en `~/.oci/config` (Windows: `%USERPROFILE%\.oci\config`), el mismo que usan el OCI CLI y el SDK (`oci setup config`). En la primera ejecución, el asistente te deja confirmar el tenancy, la región, el namespace y los compartments. Si OCI responde 401, muestra un diagnóstico local de credenciales: formato de los OCID, que la clave exista y que el fingerprint corresponda a la clave. `~/.oci/config` nunca se modifica.

## Desde el código

Requisitos: Java 21 o superior y Maven 3.9 o superior.

```bash
mvn javafx:run                         # ejecutar
mvn package                            # target/oci-bucket-explorer.jar (incluye todo)
java -jar target/oci-bucket-explorer.jar
```

Para probar con otra configuración sin tocar la real: `-Docibe.settings=/ruta/settings.json`. Las decisiones de diseño, las funcionalidades y la descripción de la interfaz están en [docs/](docs/README.md).

## Generar los binarios

`jpackage` solo crea instaladores del sistema donde se ejecuta, así que cada formato se genera en su plataforma:

| Comando | Dónde | Resultado en `dist/` |
|---|---|---|
| `packaging/package.sh dmg` | macOS | `.dmg` con el icono `assets/desktop/app.icns` |
| `packaging/package.sh msi` | Windows (Git Bash) | `.msi` con `assets/desktop/app.ico` (requiere WiX 3) |
| `WIN_JDK_TAG='jdk-21.0.6+7' packaging/package-windows-portable.sh` | macOS/Linux | `.zip` portable de Windows: runtime armado con `jlink` y el JDK de Windows (checksum verificado) |
| Etiqueta `vX.Y.Z` en GitHub | GitHub Actions | `.dmg` arm64 y x64, `.msi`, `.zip` portable de Windows y `SHA256SUMS.txt` publicados en Releases ([release.yml](.github/workflows/release.yml)) |

Para publicar una versión: sube `version` en `pom.xml` y los nombres de la tabla de descargas, anota los cambios en [CHANGELOG.md](CHANGELOG.md), haz commit y luego `git tag vX.Y.Z && git push origin vX.Y.Z`.

## Idioma

Español (por defecto) e inglés. La primera vez se detecta el idioma del sistema operativo, y el asistente muestra un selector *Idioma / Language* desde la primera pantalla; también está en Preferencias, antes de Tema. Los textos de la interfaz se escriben en español en el código y se traducen con `I18n.t(...)` desde `src/main/resources/io/github/edronald7/ocibe/i18n/en.properties`.

## Apariencia

- **Tema claro/oscuro:** por defecto sigue al sistema operativo y cambia en vivo si lo cambias en el sistema (JavaFX 23, `Platform.Preferences`). El botón de la cabecera (☀/☾/◐) alterna entre *Según el sistema*, *Claro* y *Oscuro*; también está en Configuración → Preferencias. Se guarda como `theme` en `settings.json`.
- **Marca:** iconos, logos y splash salen de [assets/](assets/README.md) y se empaquetan como recursos sin duplicarse.
  - Iconos de ventana: `icons/small-*` hasta 48 px, `icons/app-*` para tamaños mayores.
  - Dock de macOS: `app-512`.
  - Logo del asistente: versión para fondo claro u oscuro según el tema.
  - Splash al iniciar.

## Configuración: `config.ini`

Los datos de conexión de cada perfil viven en `~/.oci-bucket-explorer/config.ini`. Tiene el mismo estilo que `~/.oci/config` y puedes editarlo a mano: la app lo relee al volver a la ventana principal, sin reiniciar. El asistente y el botón **+** junto al compartment escriben en este mismo archivo y conservan tus comentarios.

```ini
[DEFAULT]
tenancy   = ocid1.tenancy.oc1..aaaa      ; vacío = el de ~/.oci/config
region    = us-ashburn-1                 ; región de conexión y por defecto
namespace = minamespace                  ; vacío = se detecta al conectar
regions   = us-ashburn-1, sa-santiago-1  ; regiones del selector
default_compartment = b2b-prod
compartment.b2b-prod = ocid1.compartment.oc1..aaaa
compartment.b2c-prod = ocid1.compartment.oc1..bbbb
```

- **Compartments:** se agregan con **alias + OCID**. OCI solo identifica compartments por OCID; el alias es el nombre que ves en la app. No se necesita permiso para listar compartments: basta con tener acceso a los buckets de los que agregues. "Verificar acceso" lo comprueba listando sus buckets.
- **Buscar en OCI:** si tu usuario sí puede listar compartments, el asistente los ofrece con su ruta completa (`DATALAKE-PROD / B2B`), porque suele haber nombres repetidos.
- **`settings.json`:** guarda solo preferencias: temp, tamaño máximo de vista previa, carga del árbol y de la lista (por carga y tope de peticiones), hilos, idioma, tema y favoritos.
- **Asistente:** si ya existe `config.ini`, no aparece al iniciar.

## Cómo está organizado

| Paquete | Qué contiene |
|---|---|
| `core.settings` | `config.ini` por perfil (tenancy, región, namespace, regiones, compartments) y `settings.json` (preferencias, favoritos) |
| `core.oci` | Sesión por perfil (un cliente por región), listado **por nivel**, operaciones de objetos y lectura del `_delta_log` |
| `core.tasks` | Cola de tareas: copiar, mover, renombrar carpeta, eliminar, subir y descargar, con N hilos, pausa, cancelación y log |
| `core.preview` | DuckDB embebido (parquet/CSV, filtro, orden, SQL, exportar), detección de CSV, footer de parquet y carpeta temporal |
| `ui` | Pantallas: explorador, visor, asistente, Copiar/Mover, Eliminar, CSV, Tareas, Replicar bucket, Acerca de y Salir; tema e iconos |

### Decisiones clave

- **Nunca se recorre más de un nivel al navegar.** `ListObjects` usa `delimiter="/"`, así que el resultado es solo el nivel actual. Pero OCI aplica el `limit` a los objetos que recorre, no a las carpetas: cuando el `nextStartWith` cae dentro de una carpeta ya listada, se salta su contenido. La carga es **progresiva** (los elementos aparecen mientras llegan) y se detiene al juntar los de una carga o al llegar al tope de peticiones: **árbol** 10 carpetas / 15 peticiones con "Mostrar más…", **lista** 25 elementos / 30 peticiones con "Cargar más…". Los cuatro valores se configuran en Preferencias.
- **Dos filtros por prefijo, independientes** (se aplican con *Aplicar* o Enter; OCI solo recorre lo que empieza por el prefijo): en el **árbol**, `Filtro por prefijo: [____] Aplicar ✕`, siempre visible y **fijo sobre las carpetas de la raíz del bucket**; se conserva al navegar y se quita con la ✕ o al cambiar de bucket. En la **lista**, una fila compacta debajo de Copiar/Mover… que aparece cuando la carpeta tiene más elementos por cargar y se quita al cambiar de carpeta.
- **Lo costoso se pide explícitamente.** El tamaño de una carpeta se calcula solo con el botón "Calcular". Copiar, mover o eliminar carpetas cuenta los objetos antes de ejecutar y luego va a la cola de tareas.
- **Copiar es del lado del servidor** (`CopyObject` + work request): los datos no pasan por tu equipo. **Mover** es copiar y eliminar el origen solo después de confirmar la copia. Dentro del mismo bucket, mover y renombrar usan `RenameObject`, que solo cambia metadatos y es mucho más rápido.
- **Tablas Delta:** se detectan con una petición `limit=1` a `_delta_log/` por carpeta. La versión y el historial se leen del checkpoint y de los JSON de commit, sin tocar los datos.
- **Parquet de más del límite:** se descargan solo los bytes del footer, que se colocan en un archivo disperso del mismo tamaño. DuckDB lee de ahí el esquema y la metadata sin necesitar los datos.
- **Replicar o mover un bucket completo** (clic derecho sobre el bucket, o el panel de detalles en la raíz): copia del lado del servidor a otra región o compartment. Crea el bucket destino si no existe. La duración se estima con los contadores aproximados de `GetBucket` (sin recorrer el bucket) y se recalcula con la velocidad real. Se puede ejecutar en primer plano (ventana de progreso que bloquea la principal y se puede pasar a segundo plano) o en la cola de tareas. Mover dentro de la misma región conservando el nombre es instantáneo (`UpdateBucket` cambia el compartment). Para retomar una replicación interrumpida, se vuelve a lanzar con «Omitir si es idéntico».
- **Vista previa:** copia local de solo lectura en `temp/`. Al salir se pide confirmación para borrarla (se borra por defecto).

## Atajos

| Atajo | Acción |
|---|---|
| `Ctrl/Cmd+L` | Enfocar la barra de ruta (acepta `oci://bucket@ns/prefijo/`) |
| `Ctrl/Cmd+F` | Mostrar y enfocar el filtro por prefijo de la lista |
| `Enter` / doble clic | Abrir carpeta o vista previa |
| `Backspace` o `Cmd+↑` | Subir un nivel |
| `Espacio` | Vista previa |
| `F2` | Renombrar |
| `Supr` o `Cmd+Backspace` | Eliminar |
| `Ctrl/Cmd+C` · `X` · `V` | Copiar / cortar / pegar (abre Copiar/Mover con el destino prellenado) |
| `Ctrl/Cmd+D` | Añadir a favoritos |
| `F5` | Actualizar el nivel |

## Pruebas

```bash
mvn test
```

Cubren:

- Rutas `oci://` y tipos de archivo.
- Paginación por nivel saltando carpetas grandes.
- Mapeo de claves al copiar, renombrar y replicar, y la estimación de duración.
- Detección de CSV (separador, decimal, encoding, gzip).
- DuckDB (datos, esquema, metadata, SQL, exportar) y la metadata leída solo del footer.
- `config.ini` (lectura, escritura conservando comentarios y migración).
- Diagnóstico de credenciales.
- Traducciones al inglés.

`src/test/.../ui/SnapshotRunner` es una herramienta de desarrollo, no una prueba automática. Abre pantallas (`main`, `wizard`, `viewer`, `csv`, `tasks`, `progress`, `replicate`, `addcomp`, `about`, `exit`), ejecuta un guion (`click:`, `tab:`, `uri:`, `treefilter:`, `listfilter:`, `theme:`, `shot:`) y guarda capturas PNG.

## Soporte y licencia

- **Soporte:** edronald7@gmail.com. En la app, el botón **ⓘ** de la cabecera abre *Acerca de*. Allí «Escribir a soporte» abre tu cliente de correo con la versión de la app, Java y el sistema operativo ya incluidos.
- **Código fuente y problemas:** https://github.com/edronald7/oci-bucket-explorer
- **Licencia:** [MIT](LICENSE).


Proyecto independiente, no afiliado ni respaldado por Oracle. Oracle y OCI son marcas de Oracle Corporation.
