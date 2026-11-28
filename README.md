# OriginZeroLagPdf (`v2.1`)

A native, low-latency PDF annotation and note-taking application built for the **MobiScribe Origin** (Android 8.1 / Netronix E-Ink framework).

Standard Android PDF readers typically incur 80–150 ms of digitizer-to-screen lag on E-Ink panels. `OriginZeroLagPdf` hooks into Netronix's Hardware Composer fast path (`HWC_EINK_HANDWRITTEN`) to deliver responsive stylus input alongside multi-layer annotations, insertable note pages, and persistent `.origin.json` sidecar files.

## Demo

Watch the video demonstration on YouTube Shorts: [OriginZeroLagPdf Demo](https://youtube.com/shorts/0AIy060GiPM?is=WqFDdJ6vS8EJWIdA)

---

## Download & Install APK on MobiScribe Origin

### 1. Download the Release APK
1. Go to the **Releases** section on the right side of the repository page (or open `https://github.com/sumeet95/OriginZeroLagPdf/releases`).
2. Open the latest release (`v2.1`) and download the attached `.apk` file under **Assets** (for example, `OriginZeroLagPdf-v2.1.apk` or `app-debug.apk`).

### 2. Transfer & Install on Your MobiScribe Origin

#### Option A: Transfer via USB Cable or File Manager
1. Connect your **MobiScribe Origin** to your computer via USB and set the USB mode on the device to **File Transfer (MTP)**, or place the `.apk` on a microSD card / cloud drive accessible from the Origin.
2. Copy the downloaded `.apk` into the Origin's `Download` folder (or microSD card).
3. On the MobiScribe Origin, open the built-in **File Manager** / **Files** app and navigate to `Download`.
4. Tap the `.apk` file to install it. If Android prompts you to allow app installs from unknown sources for your file manager or browser, grant permission and tap **Install**.

#### Option B: Install Over ADB from Your Computer
1. Enable **USB Debugging** on the MobiScribe Origin under **Settings → System → Developer options** (or connect over ADB Wi-Fi if already paired).
2. Open PowerShell or a terminal in the folder containing the downloaded `.apk` and run:
   ```powershell
   adb install -r OriginZeroLagPdf-v2.1.apk

---

## Architecture & Hardware Integration

### 1. Compile-Only Stubs vs. Runtime OEM Framework
* **Compile Time:** Standard Android SDKs (`android.jar`) do not declare Netronix classes such as `android.view.HandwrittenView` or `Surface.startHandwritten()`. The project includes `ntx-framework-stubs.jar` with matching method signatures and links it via `compileOnly` in `app/build.gradle`.
* **Runtime:** Because the stubs are `compileOnly`, Gradle excludes them from `app-debug.apk`. On the MobiScribe Origin, Android's runtime resolves those classes against `/system/framework/framework.jar` and `/system/lib/libandroid_runtime.so`, connecting directly to Netronix's Wacom digitizer handling and NXP's `mxc_epdc_fb` driver via `hwcomposer.ntx.so` / `hwcomposer.imx6.so`.

### 2. Dual-Layer Rendering & Handoff Timing
* **Hardware Overlay (`HardwareInkOverlay`):** Subclasses `HandwrittenView` and calls `Surface.startHandwritten()` with `HWC_EINK_HANDWRITTEN` (`0x00040000`) so active stylus strokes render through the hardware fast path without waiting on UI-thread or GPU composition.
* **PDF & Cached Ink Layer (`PdfLayerView`):** Renders the PDF page bitmap (with optional `ColorMatrix` contrast boost) alongside `cachedInkBitmap`, which holds committed strokes.
* **Preventing Mid-Stroke Flicker & Wipes:** Broadcasting a full `GLOBAL_REFRESH` while `HWC_EINK_HANDWRITTEN` is active can clear unbaked pixels in the EPDC buffer. Instead, finished strokes append to `unbakedHardwareStrokes`, commit to `cachedInkBitmap` after an idle delay (`2500 ms`, guarded while `isStylusDown` is true), and clear the hardware canvas only after a `60 ms` handoff delay so multi-stroke handwriting remains intact.

### 3. Stylus Tail-Eraser & Gesture Routing
* **Immediate Hardware Suspension:** Detecting `MotionEvent.TOOL_TYPE_ERASER` or a stylus button on `ACTION_DOWN` calls `ntxSurface.suspendHandWrite(true)` before hardware ink draws, preventing stray pen marks prior to software stroke or area erasure, then restores pen state on `ACTION_UP`.
* **Finger vs. Stylus Handling:** Single-finger horizontal swipes turn pages when unzoomed (`|dx| > 130 px` and `|dx| > |dy| * 1.8`), two-finger gestures pinch-zoom and pan (`1.0x`–`4.0x`), and stationary finger rests do not trigger accidental strokes.

### 4. Sidecar Persistence & Export Pipeline
* **`.origin.json` Sidecar Files:** Page slots, inserted note page templates, up to 5 layers per page, visibility flags, and resampled stroke points are serialized to `<filename>.pdf.origin.json` next to the source PDF so annotations remain re-editable across sessions without modifying the original PDF.
* **Layer-Aware Export & Sharing:** Exporting iterates through `pageSlots` and draws only layers where `layer.visible` is true into a `PdfDocument`. `PdfExportProvider` serves exported files via `content://` URIs with `FLAG_GRANT_READ_URI_PERMISSION` for Android 8.1 share and email intents.

---

## Features

* **Pens & Highlighter:** Fountain Pen, Ballpoint Pen, and Multiply-blended Highlighter with 5 width presets (`XS`–`XL`) and 4 greyscale shades (`Blk`, `DkG`, `MdG`, `LtG`).
* **Erasers & Shape Snapping:** Stroke Eraser, Area Eraser, physical stylus tail eraser support, and shape snapping (`Free`, `Line`, `Rect`, `Oval`).
* **Lasso Selection:** Circle strokes to drag-move, duplicate, or delete selections.
* **Layers & Note Pages:** Up to 5 layers per page (`L1`–`L5`) with `Hide`/`Show` visibility toggles and `-Layer` removal, plus insertable `Blank`, `Ruled`, and `Dot-Grid` note pages (`+Pg`).
* **Navigation & Display Controls:** Two-finger pinch-zoom/pan, horizontal swipe page turns, `Bold` PDF contrast boost, manual `GC16` refresh (`Ref`), and full-page layer clear (`Clr`).
* **Save & Email Export:** Save flattened PDFs to `Downloads/` or attach them directly to an email intent with only visible layers rendered.

---

## Repository Structure

```text
app/
├── libs/
│   └── ntx-framework-stubs.jar        # Compile-only stubs for Netronix HandwrittenView & Surface APIs
└── src/main/
    ├── AndroidManifest.xml            # Storage permissions & PdfExportProvider declaration
    └── java/com/sumeet/originpdf/
        ├── MainActivity.java          # Full-width toolbar, sub-bars, PDF picker & export flow
        ├── PdfAnnotatorView.java      # Dual-layer canvas, batch caching, layers, lasso & JSON sidecar
        ├── NtxEinkBridge.java         # Netronix E-Ink permission & refresh helpers
        ├── EinkIconDrawable.java      # Custom Canvas vector icons with active-state inversion
        └── PdfExportProvider.java     # Zero-dependency ContentProvider for Android 8.1 file sharing


