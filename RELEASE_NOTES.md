# Camera Pix — Notas de versión

## v3.3.1

### Correcciones y mejoras del dial de zoom
- **Dial giratorio con marcador fijo**: el triángulo de color queda SIEMPRE fijo en el centro superior del arco; lo que gira al arrastrar es la escala completa (ticks + etiquetas), estilo rueda. Se eliminó la aguja que tapaba los textos ("1x", "2x", "10x").
- **Alineación exacta ticks ↔ etiquetas**: ambos comparten exactamente la misma fórmula logarítmica; cada stop tiene su tick largo dedicado y, al centrarlo bajo el marcador, el valor es exacto (1.0x, 2.0x, 10.0x…).
- **Tap directo a los números**: toca 0.6x / 1x / 2x / 4x / 10x / 60x para saltar al tiro con animación spring.
- **Snap magnético**: al arrastrar, la escala se imanta ligeramente al pasar por cada stop y la inercia asienta en el más cercano para que el valor siempre aterrice exacto.
- **Lectura del zoom** arriba del marcador fijo, siempre visible y sin líneas que la tapen.
- Se mantienen el diseño Fluent acrílico (blur en Android 12+), la inercia con física de rueda, los haptics por tick y el soporte completo de Visión Nocturna.
