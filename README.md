OriginZeroLagPdf (v2.1)

A native, zero-latency PDF annotation and note-taking application built specifically for the MobiScribe Origin (Android 8.1 / Netronix E-Ink framework).

Unlike standard Android PDF apps that suffer from 80–150 ms of digitizer-to-screen lag on E-Ink displays, OriginZeroLagPdf hooks directly into Netronix's proprietary Hardware Composer fast path (HWC_EINK_HANDWRITTEN) to match the native writing responsiveness of the stock nNote application while adding multi-layer PDF workflows, re-editable sidecar persistence, and insertable note pages.

---

Key Features

1. Zero-Latency E-Ink Writing Pipeline
- Direct EPDC Fast Path: Subclasses android.view.HandwrittenView and calls Surface.startHandwritten() to attach the HWC_EINK_HANDWRITTEN (0x00040000) layer flag, routing Wacom EMR stylus coordinates straight from the kernel digitizer driver to the NXP mxc_epdc_fb display controller in A2/DU waveform mode.
- Dual-Layer Flicker-Free Rendering:
  - Top Layer (HardwareInkOverlay): Renders active ink immediately with zero GPU/UI-thread latency.
  - Bottom Layer (PdfLayerView): Renders the PDF page and baked strokes (cachedInkBitmap).
  - Race-Condition & Flicker Prevention: Avoids broadcasting GLOBAL_REFRESH mid-sentence (which resets the hardware framebuffer), delays batch commits (2500 ms idle pause, guarded against isStylusDown), and enforces a 60 ms software-paint handoff before clearing hardware ink so letters never blink or vanish while writing.

2. nNote-Inspired Toolset & Stylus Hardware Support
- Pens & Highlighter: Fountain Pen (pressure-sensitive), Ballpoint Pen, and Multiply-blended Highlighter with 5 stroke widths (XS–XL) and 4 E-Ink greyscale shades (Blk, DkG, MdG, LtG).
- Dual Erasers + Stylus Tail Eraser: Switch between Stroke Eraser (whole-stroke deletion) and Area Eraser, or simply flip the stylus to use its physical tail eraser (TOOL_TYPE_ERASER / side button), which immediately suspends hardware ink (suspendHandWrite(true)) to prevent ghost strokes.
- Shape Snapping: Cycle between Free (freehand), Line, Rect (rectangle), and Oval (circle/ellipse) with automatic point resampling so snapped shapes remain selectable and stroke-erasable.
- Lasso Selection: Circle any strokes to drag-move, duplicate, or delete selections.

3. Layers, Note Pages & Persistence
- Up to 5 Annotation Layers per Page (L1–L5): Create, switch, toggle visibility (Hide/Show), or delete (-Layer) independent layers on any page for active-recall studying or diagramming.
- Insertable Note Pages (+Pg): Insert Blank, Ruled, or Dot-Grid pages anywhere inside a PDF document.
- Automatic .origin.json Sidecar Persistence: Automatically serializes all page slots, layers, and vector stroke paths to <filename>.pdf.origin.json alongside the source PDF so annotations remain editable across sessions without altering the original file.
- Flattened PDF Save & Email Export (Save): Exports a flattened PDF containing all inserted note pages and only currently visible layers—either directly to Downloads/ or via Android's share/email sheet (PdfExportProvider).

4. E-Ink Navigation & Readability
- Palm Rejection & Gestures: Two-finger pinch-to-zoom/pan (1.0x–4.0x) and single-finger horizontal swipe page turns (|dx| > 130 px) while ignoring stationary palm rests.
- PDF Contrast Boost (Bold): Applies a ColorMatrix black-point/contrast curve to darken faint scanned PDF text on E-Ink without altering exported files.
- Manual Refresh (Ref) & Page Clear (Clr): On-demand full GC16 waveform refresh to clear ghosting, plus one-tap full-page layer wipe.

---

Project Structure

app/
├── libs/
│   └── ntx-framework-stubs.jar        # Compile-only stubs for Netronix HandwrittenView & Surface APIs
└── src/main/
    ├── AndroidManifest.xml            # Storage permissions & PdfExportProvider declaration
    └── java/com/sumeet/originpdf/
        ├── MainActivity.java          # Full-width E-Ink icon toolbar, sub-toolbars, file picker & export
        ├── PdfAnnotatorView.java      # Dual-layer canvas, batch stroke caching, layers, lasso & JSON persistence
        ├── NtxEinkBridge.java         # Reflection & broadcast bridge for ntx.eink_control permissions/waveforms
        ├── EinkIconDrawable.java      # Resolution-independent Canvas vector icons with active-state inversion
        └── PdfExportProvider.java     # Zero-dependency ContentProvider for Android 8.1 email attachments

---

Build & Install

Prerequisites:
- JDK 17 (or compatible with Gradle 8.5)
- Android SDK (API 27 / Android 8.1 target)
- Compile-Only Netronix Stubs: app/libs/ntx-framework-stubs.jar (declared as compileOnly in app/build.gradle so the APK links against /system/framework/framework.jar on the MobiScribe Origin at runtime)
- ADB connected to the MobiScribe Origin over USB or Wi-Fi

Build & Deploy via PowerShell:
.\gradle-8.5\bin\gradle.bat assembleDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
