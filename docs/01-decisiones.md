# 01 · Objetivos y decisiones de diseño

## Objetivo

Un explorador de archivos, al estilo del Explorador de Windows, para buckets de OCI Object Storage que funcionan como datalake:

- Se conecta con el SDK oficial de OCI usando `~/.oci/config` (perfil `DEFAULT` por defecto).
- La región y el compartment se cambian en cualquier momento desde la barra superior.
- Los buckets aparecen como "unidades" en la barra lateral, con su árbol de carpetas.
- Permite crear, renombrar, copiar, mover y eliminar carpetas y objetos, también entre buckets, compartments y regiones.
- Permite replicar o mover un bucket completo a otra región o compartment.
- Muestra una vista previa de archivos de datos livianos (`.parquet`, `.csv`, `.csv.gz`, `.txt`, `.txt.gz`) descargándolos a una carpeta temporal local. El visor toma como referencia [parquet-viewer-python](https://github.com/edronald7/parquet-viewer-python).

## El problema principal

Un bucket de datalake puede tener cientos de miles de carpetas y millones de objetos. Por eso **la lectura siempre se limita al nivel actual**: si la raíz tiene 5 carpetas y cada una contiene 500 mil subcarpetas, abrir el bucket lista solo esas 5.

Hay dos detalles de OCI que condicionan el diseño:

- **No existen carpetas reales.** Son prefijos de los nombres de objeto. Renombrar, mover o eliminar una "carpeta" implica una operación por cada objeto que contiene.
- **Los permisos suelen ser parciales.** Muchos usuarios no pueden listar todos los compartments, o sí pueden listarlos pero no ven los buckets de algunos. En ese caso OCI responde `404 NamespaceNotFound`.

## Decisiones

| Tema | Decisión |
|---|---|
| Niveles muy grandes | **Carga progresiva con tope de peticiones.** Los elementos se ven mientras llegan. Cada carga se detiene al juntar 10 carpetas en el árbol o 25 elementos en la lista, o al llegar a 15/30 peticiones, y «Mostrar más…» / «Cargar más…» continúan donde se quedó. Como OCI aplica el `limit` a los objetos recorridos, cuando el `nextStartWith` cae dentro de una carpeta ya listada se salta su contenido. Nunca se recorren subcarpetas. |
| Motor de operaciones | **OCI Java SDK** directo (`CopyObject`, `RenameObject`, `DeleteObject`, work requests). No depende de la CLI `oci`. |
| Copiar y mover | **Del lado del servidor:** los datos no pasan por el equipo. Mover = copiar y eliminar el origen solo tras confirmar la copia. Dentro del mismo bucket, mover y renombrar usan `RenameObject`, que solo cambia metadatos. |
| Operaciones masivas | **Cola de tareas:** conteo previo (cancelable) y ejecución en segundo plano con N hilos, progreso, pausa, cancelación y log de errores. |
| Replicar un bucket | **Copia completa del lado del servidor** a otra región o compartment, creando el bucket destino si no existe. La duración se estima con los contadores aproximados de `GetBucket` (sin recorrer el bucket). Se puede ver en primer plano o dejarla en la cola. Mover en la misma región sin cambiar el nombre es instantáneo (`UpdateBucket`). |
| Conexión | **Selector de perfil** de `~/.oci/config`. El tenancy, la región y el namespace se pueden confirmar o corregir sin tocar ese archivo. Si OCI responde 401, se muestra un diagnóstico local de credenciales. |
| Compartments | **Alias + OCID**, agregados a mano o buscados en OCI si hay permiso. OCI solo identifica compartments por OCID; el alias es el nombre que se ve en la app. |
| Dónde se guarda | `~/.oci-bucket-explorer/config.ini`: datos de conexión por perfil, en el estilo de `~/.oci/config`, editable a mano y releído en caliente. `settings.json`: preferencias y favoritos. |
| Archivos temporales | **Al salir se pide confirmación** para borrar `temp/`, con el borrado marcado por defecto y la opción "Conservar para la próxima sesión". |
| Visor de datos | DuckDB embebido: datos con filtro y orden, esquema, metadata parquet, consultas SQL y exportación a CSV. Los parquets que superan el límite muestran esquema y metadata descargando solo el footer. |
| Delta Lake | Insignia "DELTA" cuando una carpeta contiene `_delta_log/`, con la versión actual y el historial de commits. No se leen los datos de la tabla. |
| Filtros por prefijo | Dos filtros independientes, resueltos por OCI: uno fijo sobre las carpetas de la raíz en el árbol (se conserva al navegar y se quita con ✕) y uno temporal para la lista, que aparece cuando quedan elementos por cargar. |
| Idioma | Español por defecto e inglés. Se detecta del sistema operativo la primera vez y se puede elegir desde la primera pantalla del asistente. |
| Extras | Favoritos, ruta `oci://` editable, subir arrastrando archivos, copiar URI, enlaces pre-autenticados (PAR) y descarga. |
| Apariencia | Tema claro/oscuro que sigue al sistema operativo en vivo, con un botón para fijarlo. Iconos, logos y splash de [assets/](../assets/README.md). |
| Distribución | `jpackage` con su propio runtime de Java: `.dmg` en macOS y `.msi` o `.zip` portable en Windows. Los instaladores se publican en GitHub Releases. |
