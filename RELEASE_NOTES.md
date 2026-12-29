# Camera Pix — Notas de versión

## v3.3.0

### Nuevas funciones
- **Chequeo de actualizaciones**: Ajustes muestra la versión instalada real (v3.3.0) y un botón "Buscar actualizaciones" que consulta GitHub Releases. Al abrir la app hay un chequeo silencioso que, si existe una versión más nueva, muestra un diálogo estilo Fluent con las notas y botón de descarga directa del APK.
- **Zoom dinámico real**: fin al tope de 10x en dispositivos como el Xiaomi 15T. Se combina CameraX (ZoomState) con Camera2 (`SCALER_AVAILABLE_MAX_DIGITAL_ZOOM` y `CONTROL_ZOOM_RATIO_RANGE`) y, si el hardware solo reporta ~10x, se habilita zoom digital extendido limpio (hasta 60x, con recorte real en la captura). En vídeo se mantiene el tope de hardware.
- **Dial de zoom curvo estilo Fluent**: reemplaza la regla plana por un arco semicircular acrílico translúcido (blur en Android 12+, borde fino al 16%), ticks radiales, aguja indicadora, etiquetas generadas dinámicamente según el rango real del dispositivo (0.6x … 60x), arrastre angular directo con inercia y feedback háptico, y soporte completo para el modo Visión Nocturna (rojo).
- **Barra de EV ocultable** en modo Foto: oculta por defecto, con botón compacto ☀ que muestra el valor junto al icono cuando es distinto de 0.
- **Modo inicial "Foto"** al abrir la app (antes "Luna").

### Mejoras de rendimiento
- **Mini-Editor**: Luz/Contraste/Color se aplican en vivo por GPU (ColorFilter) — cero lag arrastrando los sliders; el render real de Bitmap solo se ejecuta al cambiar efectos/recorte o al exportar, reciclando el bitmap anterior.
- **Telemetría en vivo** (histograma, cebras, peaking, radar, VU) aislada en sub-composables: los ticks ya no recomponen toda la pantalla de cámara.
- **Analizador en vivo** sin asignaciones innecesarias por frame y radar de encuadre limitado a ~3 fps.
