# Camera Pix

**Camera Pix** es una aplicación de cámara avanzada para Android desarrollada por **Pixel Alquimia Studios**, construida con **Jetpack Compose**, **Material 3** y **CameraX / Camera2 Interop**. Está pensada para ofrecer controles manuales de nivel profesional, astrofotografía (modo Luna con apilado de fotogramas) y herramientas computacionales en un solo lugar.

---

## ✨ Funciones principales

- **Modo Luna:** Temporizador, disparador por estabilidad (giroscopio), apilado de ráfaga alineado por centroide, eliminación de halo cromático (`Anti-Halo`) y mejora de detalle (`Cráter+`).
- **Modo Pro:** Control manual de obturación, ISO, balance de blancos en Kelvin (`AWB` / `2500K–7500K`), enfoque manual y presets guardables (incluye *Luna Looney 11*, *Noche Ciudad* y *Deporte / Acción*).
- **Video Pro:** Grabación en `1080p` / `4K`, selección de `24 / 30 / 60 fps`, regla de `180°`, máscara `21:9`, bloqueo AE/AF y medidor de audio VU en vivo.
- **Retrato:** Bokeh computacional con estilo *Circular* o *Anamórfico* e intensidad ajustable.
- **Panorámica:** Captura guiada horizontal o vertical con vista fantasma de alineación y unión automática.
- **Larga Exposición:** Modos *Agua Sedosa*, *Estelas Luz* y *Borrar Gente* procesados en franjas de memoria eficiente.
- **Escáner de Documentos:** Mejora de contraste para texto sobre papel con exportación a **JPG** y **PDF**.
- **Herramientas en vivo:** Zoom híbrido hasta `60x` con **Radar PiP** (`≥15x`), histograma, cebras de exposición, *focus peaking*, nivel de horizonte, visión nocturna (UI roja) y **Camera2 Inspector**.
- **Mini-Editor integrado:** Ajuste de luz, contraste, color, recorte de aspecto, `Anti-Halo`, nitidez, comparación *antes/después* y exportación limpia sin metadatos GPS/EXIF.

---

## 📥 Descargas

Puedes descargar el APK compilado directamente desde la sección de [Releases en GitHub](https://github.com/Pixel-Alquimia-Studios/Camera-Pix/releases):

| Versión | Estado | Descarga | Notas |
| :--- | :--- | :--- | :--- |
| **v3.1.0** | Última | [Camera-Pix-3.1.0.apk](https://github.com/Pixel-Alquimia-Studios/Camera-Pix/releases/download/v3.1.0/Camera-Pix-3.1.0.apk) | APK versionado, Gradle 9.5.0, fixes de memoria en `BurstProcessor`, `ExecutorService` y balance de blancos (`kelvinToRggb`). |
| **v3.0.1** | Anterior | [Ver release v3.0.1](https://github.com/Pixel-Alquimia-Studios/Camera-Pix/releases/tag/v3.0.1) | Versión previa a los ajustes de build y estabilidad. |
| **v1.0.0** | Inicial | [Ver release v1.0.0](https://github.com/Pixel-Alquimia-Studios/Camera-Pix/releases/tag/v1.0.0) | Primera versión pública. |

> **Nota:** Para instalar el APK, habilita *"Instalar aplicaciones de fuentes desconocidas"* en los ajustes de Android.

---

## 🚀 Requisitos y compilación rápida

- **Android mínimo:** API 26 (Android 8.0) • **Target / Compile SDK:** 35
- **JDK:** 17 (CI) o JBR 25 (Android Studio con Gradle `9.5.0`)
- **Gradle Wrapper:** `9.5.0` • **AGP:** `8.13.2` • **Kotlin:** `1.9.24`

### Clonar y compilar

```bash
git clone https://github.com/Pixel-Alquimia-Studios/Camera-Pix.git
cd Camera-Pix
./gradlew :app:assembleDebug
```

El APK generado se guardará en:

```text
app/build/outputs/apk/debug/Camera-Pix-3.1.0.apk
```

---

Desarrollado por **Pixel Alquimia Studios**.
