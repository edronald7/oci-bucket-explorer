# 03 · Interfaz y experiencia de usuario

![Explorador principal](../oci-bucket-explorer.png)

## Principios

1. **Nunca más de un nivel.** El listado usa `delimiter="/"` y páginas de 1.000, y la barra de estado lo dice ("no se recorren subcarpetas").
2. **Lo costoso se pide explícitamente.** El tamaño de una carpeta no se calcula solo; las operaciones masivas cuentan los objetos antes de ejecutarse y luego van a la cola.
3. **No bloquear al usuario.** Las tareas corren en segundo plano y se puede seguir navegando.
4. **Transparencia.** Avisos claros sobre la privacidad de `temp/`, el coste de copiar entre regiones y qué significa "mover".
5. **Sin callejones sin salida.** Un parquet de más de 100 MB igual muestra su esquema y metadata leyendo solo el footer. Un 401 o un compartment sin permiso se explican.
6. **Honestidad del orden.** OCI devuelve los objetos en orden lexicográfico, así que ordenar una columna solo afecta a lo ya cargado; el encabezado lo indica.
7. **Densidad de escritorio.** Filas de 32–34 px para uso con mouse, fuente del sistema para la interfaz y monoespaciada para rutas y datos.

## Tema y colores

El tema sigue al sistema operativo (claro u oscuro) y cambia en vivo. El botón ◐/☀/☾ de la cabecera lo fija en *Según el sistema*, *Claro* u *Oscuro*. Todos los colores son variables CSS con un juego para cada modo.

| Uso | Claro | Oscuro |
|---|---|---|
| Fondo | `#F6F7F9` | `#14171C` |
| Superficie (lista, paneles, diálogos) | `#FFFFFF` | `#1B1F25` |
| Borde | `#E3E6EA` | `#2E353F` |
| Texto | `#1B1F24` | `#E6E9ED` |
| Texto secundario | `#59636E` | `#9AA4AF` |
| Acento (acciones primarias, selección) | `#1F5FD1` | `#2F6FE0` |
| Peligro (eliminar) | `#B42318` | `#F0716A` |
| Delta | `#0B6E6E` | `#1C8A8A` |
| Marca ("OCI") | `#E50909` | `#E50909` |

## Pantallas

### 1. Explorador principal

- **Barra superior:** logo, Perfil, Región y Compartment (con **+** para agregar uno por OCID), indicador de tareas, tema, Acerca de, Configuración y Salir.
- **Barra de navegación:** Atrás/Adelante/Subir/Actualizar y la ruta `oci://`, editable y copiable.
- **Barra lateral (redimensionable):**
  - Favoritos, con **+** para guardar la ruta actual.
  - Buckets del compartment, con menú contextual para abrir, replicar o mover el bucket y copiar su URI.
  - Árbol de carpetas progresivo (10 por carga), con "Mostrar más…" para seguir.
  - Debajo de ÁRBOL, `Filtro por prefijo: [____] Aplicar ✕` en una fila estrecha con letra pequeña, siempre visible. Filtra solo las carpetas de la raíz del bucket en el árbol, se conserva al navegar (borde azul mientras está activo) y se quita con la ✕ o al cambiar de bucket.
- **Lista:**
  - Carpetas primero, con la insignia **DELTA** en las tablas Delta.
  - Los tamaños que superan el límite de vista previa aparecen resaltados.
  - Menú contextual con todas las operaciones y zona para subir archivos arrastrándolos.
  - Carga progresiva (25 por carga) y, al pie, el estado y el botón "Cargar más…".
  - Cuando la carpeta tiene más elementos por cargar aparece, debajo de Copiar/Mover…, una fila baja con letra pequeña: `Filtro por prefijo: [24 caracteres] Aplicar` y un mensaje. Solo filtra la lista y se quita al cambiar de carpeta.
- **Panel de detalles** (redimensionable), según lo seleccionado:
  - **Archivo con vista previa:** "Abrir vista previa" y una nota de privacidad.
  - **Parquet de más de 100 MB:** aviso y "Ver esquema y metadata" (solo el footer).
  - **Carpeta:** "Calcular tamaño", en segundo plano y cancelable.
  - **Tabla Delta:** versión, último commit, operación e historial de versiones.
  - **Varios elementos:** resumen y acciones en lote.
  - **Raíz del bucket:** "Replicar o mover este bucket".
  - **Siempre:** copiar URI, crear PAR y descargar.
- **Barra de estado:** conexión y namespace, peticiones del listado y ocupación de `temp/`.

### 2. Visor de datos

![Vista previa con consulta SQL](../oci-bucket-explorer-data-view-sql.png)

- **Encabezado:** tipo (PARQUET, CSV o TEXTO), nombre, ruta, tamaño, filas y columnas, y la nota de que es una copia local en `temp/`. Botón **Exportar a CSV**.
- **Datos:** grilla con nombre y tipo en cada encabezado, `null` en gris, números alineados a la derecha, filtro SQL, orden por columna (resuelto por DuckDB) y páginas de 200 filas.
- **Esquema:** tipo físico, tipo lógico y nulabilidad.
- **Metadata:** filas, row groups, compresión, formato y `created_by`, más las estadísticas mín/máx/nulos/codificación por columna.
- **SQL:** editor DuckDB (tabla `archivo`), Ejecutar con Ctrl/Cmd+Enter, tiempo y filas, y exportación del resultado.

### 3. Configuración (asistente de 4 pasos)

1. **Conexión:** archivo de configuración, perfil, datos leídos del perfil, tenancy, región y namespace editables, "Probar conexión" y el diagnóstico de credenciales si OCI responde 401.
2. **Regiones y compartments:** listas editables (agregar, quitar, por defecto), "Detectar regiones suscritas", "Buscar en OCI…" con filtro y "Verificar acceso". Indica la ruta de `config.ini`.
3. **Carpeta temporal:** ubicación, tarjeta de privacidad y tamaño máximo de vista previa.
4. **Preferencias:** carga de carpetas y objetos (por carga y tope de peticiones, para el árbol y para la lista), detección de Delta, conteo antes de operar, objetos ocultos (`_SUCCESS`, `.crc`), hilos de la cola, idioma y tema.

El selector *Idioma / Language* también está en la barra lateral del asistente desde la primera pantalla, y al cambiarlo el asistente se redibuja en ese idioma sin perder lo escrito.

### 4. Copiar / Mover

- Selector Copiar | Mover que cambia el título y el botón principal.
- **Origen** con el conteo de objetos y su tamaño.
- **Destino:** bucket y carpeta (con "Examinar…"); en **modo avanzado** se suman región y compartment. Muestra cómo quedará la ruta final.
- Regla para objetos que ya existen y avisos según el caso (copia entre regiones, qué hace "mover").
- El botón dice exactamente qué hará: "Copiar 48.210 objetos".

### 5. Eliminar

- Alerta en rojo "Esta acción es irreversible", con el conteo de objetos, el tamaño y la ruta completa, y una nota sobre el versionado.
- Hay que escribir el nombre de la carpeta para habilitar el botón.

### 6. Abrir CSV / texto

- Detección automática de separador, encoding, comillas, decimal, cabecera y gzip.
- La vista previa se recalcula al instante y avisa si las filas no tienen el mismo número de columnas.

### 7. Cola de tareas

- Una tarjeta por tarea, con su tipo (COPIAR, MOVER, RENOMBRAR, ELIMINAR, SUBIR, DESCARGAR, REPLICAR), origen → destino, fase y estado.
- **En curso:** barra de progreso, objetos, bytes, velocidad, tiempo restante, errores, Pausar/Reanudar y Cancelar.
- **Al terminar:** Ver log y, si hubo errores, la lista de objetos fallidos.

### 8. Replicar o mover bucket

- Origen con objetos y tamaño aproximados.
- Destino: región, compartment y nombre, con la comprobación de si el bucket existe y se creará o se usará.
- Estimación de duración con su rango y los supuestos, y los hilos elegidos.
- Ejecución en primer plano (ventana de progreso con fase, porcentaje, velocidad y tiempo restante) o en segundo plano.

### 9. Salir y Acerca de

- **Salir:** aviso de tareas activas y lista de archivos en `temp/` con su tamaño. Casilla "Conservar para la próxima sesión" desmarcada; el botón cambia entre "Borrar y salir" y "Salir y conservar".
- **Acerca de:** versión, autor, soporte (correo prellenado con datos técnicos), código fuente, enlace a issues, licencia MIT y el aviso de que el proyecto no está afiliado a Oracle.

## Atajos de teclado

| Atajo | Acción |
|---|---|
| `Ctrl/Cmd+L` | Enfocar la barra de ruta |
| `Ctrl/Cmd+F` | Mostrar y enfocar el filtro por prefijo de la lista |
| `Enter` / doble clic | Abrir carpeta o vista previa |
| `Backspace` o `Cmd+↑` | Subir un nivel |
| `Espacio` | Vista previa del archivo seleccionado |
| `F2` | Renombrar |
| `Supr` o `Cmd+Backspace` | Eliminar (abre la confirmación) |
| `Ctrl/Cmd+C` · `X` · `V` | Copiar / cortar / pegar (abre Copiar/Mover con el destino prellenado) |
| `Ctrl/Cmd+D` | Añadir a favoritos |
| `F5` | Actualizar el nivel |
