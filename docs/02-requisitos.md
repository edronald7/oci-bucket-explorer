# 02 · Funcionalidades

## Conexión y contexto

- RF-01 · Lee `~/.oci/config` y lista sus perfiles. Arranca con `DEFAULT` o con el último perfil usado.
- RF-02 · Toma usuario, fingerprint y clave del perfil sin copiarlos. El tenancy, la región de conexión y el namespace se pueden confirmar o corregir por perfil sin modificar `~/.oci/config`.
- RF-03 · "Probar conexión" muestra el namespace y la latencia. Si OCI responde 401, un diagnóstico local revisa el formato de los OCID, que la clave exista y se pueda leer, y que el fingerprint corresponda a la clave.
- RF-04 · Selectores de Perfil, Región y Compartment siempre visibles en la barra superior. Al cambiarlos se recarga la lista de buckets.
- RF-05 · Datos de conexión por perfil en `~/.oci-bucket-explorer/config.ini` (tenancy, región, namespace, regiones, compartments), editable a mano y releído al volver a la ventana. Preferencias y favoritos en `settings.json`.
- RF-06 · Compartments por **alias + OCID**: se agregan a mano (asistente o botón **+**) o se buscan en OCI, con su ruta completa, si el usuario tiene permiso. "Verificar acceso" lista los buckets de cada compartment.
- RF-07 · Regiones del selector: se agregan a mano o con "Detectar regiones suscritas".

## Navegación

- RF-10 · Los buckets del compartment activo aparecen como "unidades" en la barra lateral, con la insignia de su clase de almacenamiento si no es Standard.
- RF-11 · **Listado por nivel:** `ListObjects` con `delimiter="/"`, `prefix` igual a la ruta actual y `limit` configurable (1.000 por defecto). Nunca se recorren subprefijos al navegar.
- RF-12 · Lista central progresiva: los elementos aparecen mientras llegan; cada carga junta hasta 25 elementos o gasta hasta 30 peticiones, y "Cargar más…" continúa donde se quedó. Los valores se configuran en Preferencias.
- RF-13 · Dos filtros por prefijo independientes, resueltos en el servidor (`prefix = carpeta + texto`), que se aplican con «Aplicar» (o Enter). **Árbol:** `Filtro por prefijo: [12 caracteres] (Aplicar) (✕)` debajo de ÁRBOL, siempre visible y fijo sobre las carpetas de la raíz del bucket; se conserva al navegar, se quita con la ✕ o al cambiar de bucket, y se pone en rojo tras 3 «Mostrar más…» en la raíz. **Lista:** una fila debajo de la barra de acciones (etiqueta, campo de 24 caracteres, Aplicar y mensaje) que aparece cuando la carpeta tiene más elementos por cargar; filtra solo la lista y se quita al cambiar de carpeta.
- RF-14 · Árbol lateral progresivo: cada carga junta hasta 10 subcarpetas o gasta hasta 15 peticiones, y "Mostrar más…" continúa donde se quedó, sin límite de veces.
- RF-15 · Barra de ruta editable que acepta `oci://bucket@namespace/prefijo/`.
- RF-16 · Breadcrumbs clicables y botones Atrás, Adelante, Subir y Actualizar.
- RF-17 · Favoritos con bucket, prefijo, región y compartment.
- RF-18 · Detección de tablas Delta: una consulta con `limit=1` a `_delta_log/` por carpeta del nivel (con tope). La versión, el último commit y el historial se leen del checkpoint y de los JSON de commit.
- RF-19 · El tamaño y el número de objetos de una carpeta se calculan **solo bajo demanda**, desde el panel de detalles, en segundo plano y con opción de cancelar.
- RF-20 · Paneles redimensionables; los nombres largos se ven completos en un tooltip.

## Operaciones

- RF-21 · Crear carpeta (objeto marcador `prefijo/` de 0 bytes).
- RF-22 · Renombrar un objeto con `RenameObject`. Renombrar una carpeta renombra cada objeto que contiene y va a la cola de tareas.
- RF-23 · Copiar y mover objetos o carpetas a otro bucket y subcarpeta. En modo avanzado, también a otra región o compartment.
- RF-24 · Mover = copiar + eliminar el origen **solo después de confirmar la copia** de cada objeto.
- RF-25 · Si el objeto ya existe en el destino: Omitir, Sobrescribir u Omitir si es idéntico (MD5, o tamaño si no hay MD5).
- RF-26 · Eliminar carpetas: diálogo irreversible con el conteo de objetos y su tamaño, que exige escribir el nombre exacto.
- RF-27 · Subir archivos y carpetas arrastrándolos a la lista o con el botón Subir (multipart para archivos grandes).
- RF-28 · Copiar la URI `oci://` y crear enlaces pre-autenticados (PAR) de solo lectura con caducidad.
- RF-29 · Descargar objetos y carpetas a una carpeta local, conservando su estructura.

## Replicar o mover un bucket completo

- RF-30 · Destino en otra región o compartment. El bucket destino se crea si no existe, con la misma clase de almacenamiento que el origen.
- RF-31 · Estimación de duración (típica y rango) con los contadores aproximados de `GetBucket` y la cantidad de hilos elegida; se recalcula con la velocidad real.
- RF-32 · Ejecución en primer plano (ventana de progreso modal que se puede pasar a segundo plano) o en la cola de tareas.
- RF-33 · Mover en la misma región sin cambiar el nombre es instantáneo: `UpdateBucket` solo cambia el compartment.
- RF-34 · Al mover, el bucket origen se puede eliminar al final si quedó vacío, escribiendo su nombre para confirmar.

## Cola de tareas

- RF-40 · Toda operación de varios objetos es una tarea: conteo previo y ejecución con N hilos (16 por defecto, configurable por tarea en la replicación).
- RF-41 · Muestra progreso en objetos y bytes, velocidad, tiempo restante, objetos omitidos y errores. Acciones: pausar, reanudar, cancelar, ver el log y ver los objetos fallidos.
- RF-42 · Indicador permanente en la barra superior ("1 tarea en curso · 62%").
- RF-43 · Al salir con tareas activas, se avisa explícitamente.

## Vista previa de datos

- RF-50 · Formatos: `.parquet`, `.csv`, `.csv.gz`, `.txt`, `.txt.gz`, además de `.log`, `.json` y otros archivos de texto como texto plano. Límite configurable (100 MB por defecto).
- RF-51 · Descarga a `temp/`, siempre de solo lectura. Nunca se escribe nada de vuelta en el bucket.
- RF-52 · Parquet: respeta los tipos físicos y lógicos (decimal, date, timestamp…).
- RF-53 · CSV/texto: detección automática de separador, encoding, comillas, decimal y cabecera, con una vista previa que se recalcula al cambiar cualquier opción.
- RF-54 · Pestañas **Datos** (grilla paginada, filtro SQL, orden por columna), **Esquema**, **Metadata** (row groups, compresión, `created_by`, estadísticas mín/máx/nulos por columna) y **SQL** (DuckDB; el archivo se expone como la tabla `archivo`).
- RF-55 · Exportar a CSV la vista filtrada o el resultado SQL.
- RF-56 · Parquet por encima del límite: **Esquema + Metadata** leyendo solo el footer con dos peticiones de rango.

## Archivos temporales

- RF-60 · `temp/` junto al ejecutable por defecto, configurable en el asistente.
- RF-61 · Al salir, diálogo con los archivos y el tamaño total. Se borran por defecto, con la opción "Conservar para la próxima sesión".
- RF-62 · Mensaje de privacidad visible: los archivos son locales y nunca se suben a ningún sitio.

## Apariencia y ayuda

- RF-70 · Tema claro/oscuro que sigue al sistema operativo en vivo, con un botón para fijar Claro u Oscuro. Se guarda en las preferencias.
- RF-71 · Iconos de ventana, Dock y app nativa, logos y splash desde `assets/`.
- RF-73 · Interfaz en español (por defecto) e inglés: se detecta del sistema operativo la primera vez y se puede elegir desde la primera pantalla del asistente o en Preferencias.
- RF-72 · "Acerca de" con la versión, el autor, el contacto de soporte (con un correo prellenado con datos técnicos), el código fuente y la licencia MIT.

## No funcionales

- RNF-01 · La interfaz nunca se bloquea: todas las llamadas a OCI se hacen fuera del hilo de JavaFX.
- RNF-02 · Coste acotado y visible: cada carga tiene un tope de peticiones (15 en el árbol, 30 en la lista), y la barra de estado muestra cuántas se hicieron. OCI aplica el `limit` a los objetos que recorre, no a las carpetas, así que cuando el `nextStartWith` cae dentro de una carpeta ya listada se salta su contenido.
- RNF-03 · Uso completo con teclado mediante atajos (ruta, filtro, abrir, subir de nivel, renombrar, eliminar, copiar/cortar/pegar, favoritos).
- RNF-04 · Sin dependencias externas: no requiere la CLI `oci` ni Python, y los paquetes nativos incluyen su propio Java 21.
