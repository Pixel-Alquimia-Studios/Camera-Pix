# Camera Pix — Notas de versión

## v3.3.2

### Corregido: chequeo de actualizaciones
- **Crítico**: faltaba el permiso `INTERNET` en el manifest, por lo que el chequeo de actualizaciones fallaba siempre y la app mostraba erróneamente "Ya tienes la última versión instalada ✔". Ahora el permiso está declarado y la búsqueda funciona.
- **Errores visibles**: si falla la red, la API responde con un HTTP != 200 (ej. límite 403) o la respuesta no se puede interpretar, Ajustes muestra el mensaje real ("Sin conexión a internet", "Error HTTP 403 (límite de peticiones de la API de GitHub)…") en lugar de fingir que estás al día.
- **Headers correctos** para la API de GitHub (`User-Agent: Camera-Pix-App`, `Accept: application/vnd.github+json`).
- **Comparación de versiones** robusta: se limpia el prefijo `v`/`V` del `tag_name` antes de comparar con la versión instalada.
- **Descarga del APK**: se detecta cualquier asset `.apk` del release (con respaldo a la página del release si no hubiera asset).
