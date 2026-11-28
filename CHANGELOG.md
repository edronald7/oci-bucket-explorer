# Cambios

## 1.1.0

- **Listado de carpetas grandes corregido.** OCI aplica el `limit` a los objetos que recorre, no a las carpetas que devuelve. Cuando las carpetas tenían miles de objetos, cada «Cargar más» traía solo 1 o 2 carpetas. Ahora se salta el contenido de cada carpeta ya listada.
- **Carga progresiva** con tope de peticiones. Árbol: 10 carpetas o 15 peticiones por carga, con «Mostrar más…». Lista: 25 elementos o 30 peticiones, con «Cargar más…». Los cuatro valores se configuran en Preferencias.
- **Filtro por prefijo en el árbol**, fijo sobre las carpetas de la raíz del bucket: se conserva al navegar y se quita con ✕.
- **Filtro por prefijo en la lista**, que aparece cuando la carpeta tiene más elementos por cargar.
- **Interfaz en inglés.** Se detecta del sistema operativo y se puede elegir en el asistente (desde la primera pantalla) o en Preferencias.
- Las casillas del asistente ya no se comen el `_` de `_delta_log` y `_SUCCESS`.

## 1.0.0

- Primera versión pública: explorador por niveles, operaciones del lado del servidor (copiar, mover, renombrar, eliminar, replicar o mover buckets), cola de tareas, vista previa de parquet/CSV/texto con DuckDB, tablas Delta, `config.ini` por perfil, tema claro/oscuro, instaladores para macOS y Windows.
