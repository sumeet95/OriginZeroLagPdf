package com.sumeet.originpdf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Point;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.view.HandwrittenView;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.View;
import android.widget.FrameLayout;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public class PdfAnnotatorView extends FrameLayout {

    private static final String TAG = "OriginPdfAnnotator";
    private static final long BATCH_COMMIT_DELAY_MS = 2500L;
    private static final long IDLE_GC16_DELAY_MS = 3500L;
    private static final long AUTO_SAVE_DELAY_MS = 3000L;
    public static final int MAX_LAYERS = 5;

    public enum ToolMode {
        FOUNTAIN_PEN,
        BALLPOINT_PEN,
        HIGHLIGHTER,
        STROKE_ERASER,
        AREA_ERASER,
        LASSO_SELECT
    }

    public enum ShapeMode {
        FREEHAND,
        LINE,
        RECTANGLE,
        CIRCLE
    }

    public enum NoteTemplate {
        BLANK,
        RULED,
        DOT_GRID
    }

    public static class PageSlot {
        public boolean isBlankNote;
        public int pdfPageIndex; // Valid when !isBlankNote
        public NoteTemplate template = NoteTemplate.BLANK;
        public List<LayerData> layers = new ArrayList<>();
        public List<StrokeItem> redoStack = new ArrayList<>();
        public int activeLayerIndex = 0;

        public PageSlot(boolean isBlankNote, int pdfPageIndex, NoteTemplate template) {
            this.isBlankNote = isBlankNote;
            this.pdfPageIndex = pdfPageIndex;
            this.template = template;
            this.layers.add(new LayerData("Layer 1", true));
        }

        public LayerData getActiveLayer() {
            if (layers.isEmpty()) {
                layers.add(new LayerData("Layer 1", true));
                activeLayerIndex = 0;
            }
            if (activeLayerIndex < 0 || activeLayerIndex >= layers.size()) {
                activeLayerIndex = 0;
            }
            return layers.get(activeLayerIndex);
        }
    }

    public static class LayerData {
        public String name;
        public boolean visible;
        public List<StrokeItem> strokes = new ArrayList<>();

        public LayerData(String name, boolean visible) {
            this.name = name;
            this.visible = visible;
        }
    }

    public static class StrokeItem {
        public Path path = new Path();
        public List<float[]> points = new ArrayList<>();
        public float strokeWidth;
        public int color;
        public boolean isHighlighter;
        public boolean isAreaEraser;
        public String shapeType = "FREEHAND";

        public void rebuildPathFromPoints() {
            path.reset();
            if (points.isEmpty()) return;
            if ("RECTANGLE".equals(shapeType) && points.size() >= 2) {
                float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
                float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
                for (float[] pt : points) {
                    if (pt[0] < minX) minX = pt[0];
                    if (pt[1] < minY) minY = pt[1];
                    if (pt[0] > maxX) maxX = pt[0];
                    if (pt[1] > maxY) maxY = pt[1];
                }
                path.addRect(minX, minY, maxX, maxY, Path.Direction.CW);
            } else if ("CIRCLE".equals(shapeType) && points.size() >= 2) {
                float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
                float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
                for (float[] pt : points) {
                    if (pt[0] < minX) minX = pt[0];
                    if (pt[1] < minY) minY = pt[1];
                    if (pt[0] > maxX) maxX = pt[0];
                    if (pt[1] > maxY) maxY = pt[1];
                }
                path.addOval(new RectF(minX, minY, maxX, maxY), Path.Direction.CW);
            } else {
                float[] first = points.get(0);
                path.moveTo(first[0], first[1]);
                for (int i = 1; i < points.size(); i++) {
                    float[] pt = points.get(i);
                    path.lineTo(pt[0], pt[1]);
                }
            }
        }

        public StrokeItem copyWithOffset(float dx, float dy) {
            StrokeItem copy = new StrokeItem();
            copy.strokeWidth = this.strokeWidth;
            copy.color = this.color;
            copy.isHighlighter = this.isHighlighter;
            copy.isAreaEraser = this.isAreaEraser;
            copy.shapeType = this.shapeType;
            copy.path = new Path(this.path);
            copy.path.offset(dx, dy);
            for (float[] pt : this.points) {
                copy.points.add(new float[]{pt[0] + dx, pt[1] + dy});
            }
            return copy;
        }
    }

    public interface SelectionStateListener {
        void onSelectionChanged(boolean hasSelection);
    }

    public interface PageStateListener {
        void onPageOrLayerChanged(int currentSlot, int totalSlots, PageSlot slot);
    }

    private File activePdfFile;
    private PdfRenderer pdfRenderer;
    private ParcelFileDescriptor fileDescriptor;
    private final List<PageSlot> pageSlots = new ArrayList<>();
    private int currentSlotIndex = 0;

    private Bitmap currentPageBitmap;
    private Bitmap cachedInkBitmap;
    private Canvas cachedInkCanvas;

    private final List<StrokeItem> unbakedHardwareStrokes = new ArrayList<>();
    private StrokeItem activeStroke;
    private boolean isStylusDown = false;
    private boolean hasUnsavedChanges = false;

    private final List<StrokeItem> selectedStrokes = new ArrayList<>();
    private final RectF selectionBounds = new RectF();
    private boolean isDraggingSelection = false;
    private float lastLassoDragX = 0f;
    private float lastLassoDragY = 0f;
    private SelectionStateListener selectionListener;
    private PageStateListener pageStateListener;

    private float viewScale = 1.0f;
    private float viewOffsetX = 0.0f;
    private float viewOffsetY = 0.0f;
    private int fingerId1 = -1;
    private int fingerId2 = -1;
    private float downFingerX = 0f;
    private float downFingerY = 0f;
    private boolean hadMultiTouch = false;
    private float oldX1, oldY1, oldX2, oldY2;

    private boolean highContrastPdf = false;

    private ToolMode currentTool = ToolMode.FOUNTAIN_PEN;
    private ShapeMode currentShape = ShapeMode.FREEHAND;
    private float penThickness = 4.0f;
    private int penColor = Color.BLACK;
    private int hardwareGreyIndex = 0;

    private final PdfLayerView pdfLayerView;
    private final HardwareInkOverlay inkOverlay;

    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable batchCommitRunnable = new Runnable() {
        @Override
        public void run() {
            flushHardwareStrokesToCache(true);
        }
    };
    private final Runnable idleCleanupRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isStylusDown) {
                flushHardwareStrokesToCache(true);
                refreshHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (!isStylusDown && unbakedHardwareStrokes.isEmpty()) {
                            NtxEinkBridge.exitFastStrokeMode(getContext());
                        }
                    }
                }, 120L);
            }
        }
    };
    private final Runnable autoSaveRunnable = new Runnable() {
        @Override
        public void run() {
            saveSidecarAnnotations();
        }
    };

    public PdfAnnotatorView(Context context) {
        super(context);
        pdfLayerView = new PdfLayerView(context);
        inkOverlay = new HardwareInkOverlay(context);

        addView(pdfLayerView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(inkOverlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public void setSelectionStateListener(SelectionStateListener listener) {
        this.selectionListener = listener;
    }

    public void setPageStateListener(PageStateListener listener) {
        this.pageStateListener = listener;
    }

    public PageSlot getCurrentSlot() {
        if (pageSlots.isEmpty()) return null;
        if (currentSlotIndex < 0 || currentSlotIndex >= pageSlots.size()) currentSlotIndex = 0;
        return pageSlots.get(currentSlotIndex);
    }

    public void openPdf(File pdfFile) throws Exception {
        saveSidecarAnnotations();
        closePdf();
        this.activePdfFile = pdfFile;
        fileDescriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
        pdfRenderer = new PdfRenderer(fileDescriptor);
        pageSlots.clear();
        unbakedHardwareStrokes.clear();
        hasUnsavedChanges = false;
        clearLassoSelection();

        // Try loading saved slot layout & layers from .origin.json; otherwise initialize 1:1 from PDF pages
        if (!loadSidecarAnnotations()) {
            int count = pdfRenderer.getPageCount();
            for (int i = 0; i < count; i++) {
                pageSlots.add(new PageSlot(false, i, NoteTemplate.BLANK));
            }
        }

        resetZoom();
        currentSlotIndex = 0;
        renderCurrentPage();
        notifyStateChanged();
    }

    public void closePdf() {
        refreshHandler.removeCallbacks(batchCommitRunnable);
        refreshHandler.removeCallbacks(idleCleanupRunnable);
        refreshHandler.removeCallbacks(autoSaveRunnable);
        saveSidecarAnnotations();
        try {
            if (pdfRenderer != null) pdfRenderer.close();
            if (fileDescriptor != null) fileDescriptor.close();
        } catch (Exception ignored) {}
    }

    // Insert a blank/ruled/dot-grid note page immediately after the current page
    public void insertBlankNotePageAfterCurrent(NoteTemplate template) {
        if (pageSlots.isEmpty()) return;
        flushHardwareStrokesToCache(false);
        clearLassoSelection();
        resetZoom();

        PageSlot newSlot = new PageSlot(true, -1, template);
        int insertAt = currentSlotIndex + 1;
        pageSlots.add(insertAt, newSlot);
        currentSlotIndex = insertAt;

        markAnnotationsDirty();
        saveSidecarAnnotations();
        renderCurrentPage();
        notifyStateChanged();
    }

    public void deleteCurrentBlankNotePage() {
        PageSlot slot = getCurrentSlot();
        if (slot == null || !slot.isBlankNote || pageSlots.size() <= 1) return;
        flushHardwareStrokesToCache(false);
        clearLassoSelection();
        pageSlots.remove(currentSlotIndex);
        if (currentSlotIndex >= pageSlots.size()) {
            currentSlotIndex = pageSlots.size() - 1;
        }
        markAnnotationsDirty();
        saveSidecarAnnotations();
        renderCurrentPage();
        notifyStateChanged();
    }

    // Layer management methods
    public void selectLayer(int layerIdx) {
        PageSlot slot = getCurrentSlot();
        if (slot == null || layerIdx < 0 || layerIdx >= slot.layers.size()) return;
        flushHardwareStrokesToCache(false);
        clearLassoSelection();
        slot.activeLayerIndex = layerIdx;
        // Auto-unhide a layer when selected as the active drawing layer
        slot.layers.get(layerIdx).visible = true;
        inkOverlay.updatePenHardwareState();
        rebuildInkCacheBitmap();
        pdfLayerView.invalidate();
        notifyStateChanged();
    }

    public void addLayerToCurrentPage() {
        PageSlot slot = getCurrentSlot();
        if (slot == null || slot.layers.size() >= MAX_LAYERS) return;
        flushHardwareStrokesToCache(false);
        clearLassoSelection();
        int nextNum = slot.layers.size() + 1;
        slot.layers.add(new LayerData("Layer " + nextNum, true));
        slot.activeLayerIndex = slot.layers.size() - 1;
        markAnnotationsDirty();
        inkOverlay.updatePenHardwareState();
        notifyStateChanged();
    }

    public void removeLayerFromCurrentPage(int layerIdx) {
        PageSlot slot = getCurrentSlot();
        if (slot == null || slot.layers.size() <= 1) return;
        if (layerIdx < 0 || layerIdx >= slot.layers.size()) return;

        flushHardwareStrokesToCache(false);
        clearLassoSelection();
        slot.layers.remove(layerIdx);

        for (int i = 0; i < slot.layers.size(); i++) {
            slot.layers.get(i).name = "Layer " + (i + 1);
        }

        if (slot.activeLayerIndex >= slot.layers.size()) {
            slot.activeLayerIndex = slot.layers.size() - 1;
        }
        slot.redoStack.clear();

        markAnnotationsDirty();
        saveSidecarAnnotations();
        inkOverlay.updatePenHardwareState();
        rebuildInkCacheBitmap();
        pdfLayerView.invalidate();
        NtxEinkBridge.triggerFullGc16Refresh(getContext());
        notifyStateChanged();
    }

    public void toggleLayerVisibility(int layerIdx) {
        PageSlot slot = getCurrentSlot();
        if (slot == null || layerIdx < 0 || layerIdx >= slot.layers.size()) return;
        flushHardwareStrokesToCache(false);
        clearLassoSelection();
        LayerData layer = slot.layers.get(layerIdx);
        layer.visible = !layer.visible;
        markAnnotationsDirty();
        inkOverlay.updatePenHardwareState();
        rebuildInkCacheBitmap();
        pdfLayerView.invalidate();
        NtxEinkBridge.triggerFullGc16Refresh(getContext());
        notifyStateChanged();
    }

    private File getSidecarFile() {
        if (activePdfFile == null) return null;
        return new File(activePdfFile.getParentFile(), activePdfFile.getName() + ".origin.json");
    }

    private void markAnnotationsDirty() {
        hasUnsavedChanges = true;
        refreshHandler.removeCallbacks(autoSaveRunnable);
        refreshHandler.postDelayed(autoSaveRunnable, AUTO_SAVE_DELAY_MS);
    }

    public void saveSidecarAnnotations() {
        if (!hasUnsavedChanges || activePdfFile == null) return;
        File sidecar = getSidecarFile();
        if (sidecar == null) return;
        try {
            JSONObject root = new JSONObject();
            root.put("version", 2);
            root.put("pdfName", activePdfFile.getName());
            JSONArray slotsArr = new JSONArray();

            for (PageSlot slot : pageSlots) {
                JSONObject slotObj = new JSONObject();
                slotObj.put("isBlank", slot.isBlankNote);
                slotObj.put("pdfIdx", slot.pdfPageIndex);
                slotObj.put("tpl", slot.template.name());
                slotObj.put("activeLayer", slot.activeLayerIndex);

                JSONArray layersArr = new JSONArray();
                for (LayerData layer : slot.layers) {
                    JSONObject lObj = new JSONObject();
                    lObj.put("name", layer.name);
                    lObj.put("vis", layer.visible);

                    JSONArray strokeArr = new JSONArray();
                    for (StrokeItem s : layer.strokes) {
                        JSONObject sObj = new JSONObject();
                        sObj.put("w", s.strokeWidth);
                        sObj.put("c", s.color);
                        sObj.put("hl", s.isHighlighter);
                        sObj.put("ae", s.isAreaEraser);
                        sObj.put("sh", s.shapeType);

                        JSONArray ptsArr = new JSONArray();
                        for (float[] pt : s.points) {
                            ptsArr.put(Math.round(pt[0] * 10f) / 10.0);
                            ptsArr.put(Math.round(pt[1] * 10f) / 10.0);
                        }
                        sObj.put("pts", ptsArr);
                        strokeArr.put(sObj);
                    }
                    lObj.put("strokes", strokeArr);
                    layersArr.put(lObj);
                }
                slotObj.put("layers", layersArr);
                slotsArr.put(slotObj);
            }
            root.put("slots", slotsArr);

            FileOutputStream fos = new FileOutputStream(sidecar);
            fos.write(root.toString().getBytes("UTF-8"));
            fos.close();
            hasUnsavedChanges = false;
            Log.i(TAG, "Saved v2 sidecar (slots + layers) to " + sidecar.getName());
        } catch (Exception e) {
            Log.e(TAG, "Failed to save sidecar JSON", e);
        }
    }

    private boolean loadSidecarAnnotations() {
        File sidecar = getSidecarFile();
        if (sidecar == null || !sidecar.exists()) return false;
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(sidecar), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();

            JSONObject root = new JSONObject(sb.toString());
            int ver = root.optInt("version", 1);

            if (ver >= 2 && root.has("slots")) {
                JSONArray slotsArr = root.getJSONArray("slots");
                for (int i = 0; i < slotsArr.length(); i++) {
                    JSONObject slotObj = slotsArr.getJSONObject(i);
                    boolean isBlank = slotObj.optBoolean("isBlank", false);
                    int pdfIdx = slotObj.optInt("pdfIdx", i);
                    NoteTemplate tpl = NoteTemplate.valueOf(slotObj.optString("tpl", "BLANK"));
                    PageSlot slot = new PageSlot(isBlank, pdfIdx, tpl);
                    slot.layers.clear();
                    slot.activeLayerIndex = slotObj.optInt("activeLayer", 0);

                    JSONArray layersArr = slotObj.getJSONArray("layers");
                    for (int l = 0; l < layersArr.length(); l++) {
                        JSONObject lObj = layersArr.getJSONObject(l);
                        LayerData layer = new LayerData(
                            lObj.optString("name", "Layer " + (l + 1)),
                            lObj.optBoolean("vis", true)
                        );
                        JSONArray strokeArr = lObj.getJSONArray("strokes");
                        parseStrokesArray(strokeArr, layer.strokes);
                        slot.layers.add(layer);
                    }
                    if (slot.layers.isEmpty()) slot.layers.add(new LayerData("Layer 1", true));
                    pageSlots.add(slot);
                }
                return !pageSlots.isEmpty();
            } else if (root.has("pages")) {
                // Backward compatibility with v1 sidecars
                int count = pdfRenderer.getPageCount();
                for (int i = 0; i < count; i++) {
                    pageSlots.add(new PageSlot(false, i, NoteTemplate.BLANK));
                }
                JSONObject pagesObj = root.getJSONObject("pages");
                Iterator<String> keys = pagesObj.keys();
                while (keys.hasNext()) {
                    String pageKey = keys.next();
                    int idx = Integer.parseInt(pageKey);
                    if (idx >= 0 && idx < pageSlots.size()) {
                        parseStrokesArray(pagesObj.getJSONArray(pageKey), pageSlots.get(idx).getActiveLayer().strokes);
                    }
                }
                return true;
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to load sidecar JSON", e);
        }
        return false;
    }

    private void parseStrokesArray(JSONArray strokeArr, List<StrokeItem> outList) throws Exception {
        for (int i = 0; i < strokeArr.length(); i++) {
            JSONObject sObj = strokeArr.getJSONObject(i);
            StrokeItem s = new StrokeItem();
            s.strokeWidth = (float) sObj.optDouble("w", 4.0);
            s.color = sObj.optInt("c", Color.BLACK);
            s.isHighlighter = sObj.optBoolean("hl", false);
            s.isAreaEraser = sObj.optBoolean("ae", false);
            s.shapeType = sObj.optString("sh", "FREEHAND");

            JSONArray ptsArr = sObj.getJSONArray("pts");
            for (int j = 0; j + 1 < ptsArr.length(); j += 2) {
                float x = (float) ptsArr.getDouble(j);
                float y = (float) ptsArr.getDouble(j + 1);
                s.points.add(new float[]{x, y});
            }
            s.rebuildPathFromPoints();
            outList.add(s);
        }
    }

    public String getActivePdfBaseName() {
        if (activePdfFile == null) return "Annotated_Document";
        String name = activePdfFile.getName();
        int dot = name.lastIndexOf('.');
        return (dot > 0) ? name.substring(0, dot) : name;
    }

    public int getPageCount() {
        return pageSlots.size();
    }

    public int getCurrentPageIndex() {
        return currentSlotIndex;
    }

    private void notifyStateChanged() {
        if (pageStateListener != null) {
            pageStateListener.onPageOrLayerChanged(currentSlotIndex, pageSlots.size(), getCurrentSlot());
        }
    }

    public void nextPage() {
        if (currentSlotIndex < pageSlots.size() - 1) {
            flushHardwareStrokesToCache(false);
            saveSidecarAnnotations();
            clearLassoSelection();
            resetZoom();
            currentSlotIndex++;
            renderCurrentPage();
            notifyStateChanged();
        }
    }

    public void prevPage() {
        if (currentSlotIndex > 0) {
            flushHardwareStrokesToCache(false);
            saveSidecarAnnotations();
            clearLassoSelection();
            resetZoom();
            currentSlotIndex--;
            renderCurrentPage();
            notifyStateChanged();
        }
    }

    public boolean toggleHighContrastPdf() {
        highContrastPdf = !highContrastPdf;
        pdfLayerView.updateContrastFilter(highContrastPdf);
        pdfLayerView.invalidate();
        NtxEinkBridge.triggerFullGc16Refresh(getContext());
        return highContrastPdf;
    }

    public void resetZoom() {
        flushHardwareStrokesToCache(false);
        viewScale = 1.0f;
        viewOffsetX = 0.0f;
        viewOffsetY = 0.0f;
        inkOverlay.updatePenHardwareState();
        rebuildInkCacheBitmap();
        pdfLayerView.invalidate();
        NtxEinkBridge.triggerFullGc16Refresh(getContext());
    }

    public ToolMode getToolMode() {
        return currentTool;
    }

    public void setToolMode(ToolMode mode) {
        flushHardwareStrokesToCache(true);
        if (mode != ToolMode.LASSO_SELECT) {
            clearLassoSelection();
        }
        this.currentTool = mode;
        inkOverlay.updatePenHardwareState();
    }

    public ShapeMode getShapeMode() {
        return currentShape;
    }

    public void setShapeMode(ShapeMode shape) {
        flushHardwareStrokesToCache(true);
        this.currentShape = shape;
    }

    public void setPenThickness(float thickness) {
        flushHardwareStrokesToCache(true);
        this.penThickness = thickness;
        inkOverlay.updatePenHardwareState();
    }

    public void setPenShade(int argbColor, int ntxGreyIndex) {
        flushHardwareStrokesToCache(true);
        this.penColor = argbColor;
        this.hardwareGreyIndex = ntxGreyIndex;
        inkOverlay.updatePenHardwareState();
    }

    private void flushHardwareStrokesToCache(boolean triggerScreenUpdate) {
        refreshHandler.removeCallbacks(batchCommitRunnable);
        if (triggerScreenUpdate && isStylusDown) {
            refreshHandler.postDelayed(batchCommitRunnable, 400L);
            return;
        }
        if (unbakedHardwareStrokes.isEmpty()) {
            inkOverlay.clearHardwareSurface();
            return;
        }

        RectF dirtyUnion = new RectF();
        RectF tmp = new RectF();
        PageSlot slot = getCurrentSlot();
        boolean activeLayerVisible = (slot != null && slot.getActiveLayer().visible);

        for (StrokeItem s : unbakedHardwareStrokes) {
            if (cachedInkCanvas != null && activeLayerVisible) {
                drawSingleStroke(cachedInkCanvas, s);
            }
            s.path.computeBounds(tmp, true);
            dirtyUnion.union(tmp);
        }
        unbakedHardwareStrokes.clear();

        if (triggerScreenUpdate) {
            pdfLayerView.invalidatePageRect(dirtyUnion, 40);
            refreshHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!isStylusDown && unbakedHardwareStrokes.isEmpty()) {
                        inkOverlay.clearHardwareSurface();
                    }
                }
            }, 60L);
        } else {
            inkOverlay.clearHardwareSurface();
        }
    }

    private void rebuildInkCacheBitmap() {
        int w = getWidth() > 0 ? getWidth() : 1080;
        int h = getHeight() > 0 ? getHeight() : 1380;
        if (cachedInkBitmap == null || cachedInkBitmap.getWidth() != w || cachedInkBitmap.getHeight() != h) {
            if (cachedInkBitmap != null) cachedInkBitmap.recycle();
            cachedInkBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            cachedInkCanvas = new Canvas(cachedInkBitmap);
        }
        cachedInkBitmap.eraseColor(Color.TRANSPARENT);
        PageSlot slot = getCurrentSlot();
        if (slot != null) {
            for (LayerData layer : slot.layers) {
                if (!layer.visible) continue;
                for (StrokeItem s : layer.strokes) {
                    if (!unbakedHardwareStrokes.contains(s)) {
                        drawSingleStroke(cachedInkCanvas, s);
                    }
                }
            }
        }
    }

    public void clearLassoSelection() {
        if (!selectedStrokes.isEmpty()) {
            selectedStrokes.clear();
            selectionBounds.setEmpty();
            if (selectionListener != null) selectionListener.onSelectionChanged(false);
            rebuildInkCacheBitmap();
            pdfLayerView.invalidate();
        }
    }

    public void deleteLassoSelection() {
        PageSlot slot = getCurrentSlot();
        if (selectedStrokes.isEmpty() || slot == null) return;
        slot.getActiveLayer().strokes.removeAll(selectedStrokes);
        markAnnotationsDirty();
        clearLassoSelection();
        NtxEinkBridge.triggerFullGc16Refresh(getContext());
    }

    public void duplicateLassoSelection() {
        PageSlot slot = getCurrentSlot();
        if (selectedStrokes.isEmpty() || slot == null) return;
        List<StrokeItem> activeList = slot.getActiveLayer().strokes;
        List<StrokeItem> copies = new ArrayList<>();
        for (StrokeItem s : selectedStrokes) {
            StrokeItem c = s.copyWithOffset(30f, 30f);
            activeList.add(c);
            copies.add(c);
        }
        markAnnotationsDirty();
        selectedStrokes.clear();
        selectedStrokes.addAll(copies);
        recomputeSelectionBounds();
        rebuildInkCacheBitmap();
        pdfLayerView.invalidate();
        NtxEinkBridge.triggerFullGc16Refresh(getContext());
    }

    private void recomputeSelectionBounds() {
        selectionBounds.setEmpty();
        RectF tmp = new RectF();
        for (StrokeItem s : selectedStrokes) {
            s.path.computeBounds(tmp, true);
            selectionBounds.union(tmp);
        }
        if (!selectionBounds.isEmpty()) {
            selectionBounds.inset(-16f, -16f);
        }
    }

    public void undoLastStroke() {
        flushHardwareStrokesToCache(false);
        clearLassoSelection();
        PageSlot slot = getCurrentSlot();
        if (slot == null) return;
        List<StrokeItem> list = slot.getActiveLayer().strokes;
        if (!list.isEmpty()) {
            StrokeItem removed = list.remove(list.size() - 1);
            slot.redoStack.add(removed);
            markAnnotationsDirty();
            rebuildInkCacheBitmap();
            pdfLayerView.invalidate();
            NtxEinkBridge.triggerFullGc16Refresh(getContext());
        }
    }

    public void redoLastStroke() {
        flushHardwareStrokesToCache(false);
        clearLassoSelection();
        PageSlot slot = getCurrentSlot();
        if (slot == null) return;
        if (!slot.redoStack.isEmpty()) {
            StrokeItem restored = slot.redoStack.remove(slot.redoStack.size() - 1);
            slot.getActiveLayer().strokes.add(restored);
            markAnnotationsDirty();
            rebuildInkCacheBitmap();
            pdfLayerView.invalidate();
            NtxEinkBridge.triggerFullGc16Refresh(getContext());
        }
    }

    public void flushAndFullRefresh() {
        flushHardwareStrokesToCache(false);
        rebuildInkCacheBitmap();
        pdfLayerView.invalidate();
        NtxEinkBridge.triggerFullGc16Refresh(getContext());
    }

    public void clearAllLayersOnCurrentPage() {
        flushHardwareStrokesToCache(false);
        clearLassoSelection();
        PageSlot slot = getCurrentSlot();
        if (slot == null) return;
        boolean clearedAny = false;
        for (LayerData layer : slot.layers) {
            if (!layer.strokes.isEmpty()) {
                layer.strokes.clear();
                clearedAny = true;
            }
        }
        slot.redoStack.clear();
        if (clearedAny) {
            markAnnotationsDirty();
            saveSidecarAnnotations();
        }
        rebuildInkCacheBitmap();
        pdfLayerView.invalidate();
        NtxEinkBridge.triggerFullGc16Refresh(getContext());
    }

    public void clearCurrentPageStrokes() {
        flushHardwareStrokesToCache(false);
        clearLassoSelection();
        PageSlot slot = getCurrentSlot();
        if (slot == null) return;
        List<StrokeItem> list = slot.getActiveLayer().strokes;
        if (!list.isEmpty()) {
            list.clear();
            markAnnotationsDirty();
            rebuildInkCacheBitmap();
            pdfLayerView.invalidate();
            NtxEinkBridge.triggerFullGc16Refresh(getContext());
        }
    }

    private Bitmap renderNoteTemplateBitmap(int w, int h, NoteTemplate template) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.WHITE);
        Canvas c = new Canvas(bmp);
        Paint guidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        guidePaint.setColor(Color.parseColor("#CCCCCC"));
        guidePaint.setStrokeWidth(1.5f);

        if (template == NoteTemplate.RULED) {
            int spacing = 54;
            for (int y = 110; y < h - 60; y += spacing) {
                c.drawLine(60, y, w - 60, y, guidePaint);
            }
            // Left margin line
            guidePaint.setColor(Color.parseColor("#AAAAAA"));
            c.drawLine(110, 60, 110, h - 60, guidePaint);
        } else if (template == NoteTemplate.DOT_GRID) {
            guidePaint.setColor(Color.parseColor("#999999"));
            int spacing = 44;
            for (int y = 70; y < h - 50; y += spacing) {
                for (int x = 70; x < w - 50; x += spacing) {
                    c.drawCircle(x, y, 2.0f, guidePaint);
                }
            }
        }
        return bmp;
    }

    private void renderCurrentPage() {
        PageSlot slot = getCurrentSlot();
        if (slot == null) return;
        int width = getWidth() > 0 ? getWidth() : 1080;
        int height = getHeight() > 0 ? getHeight() : 1380;

        if (currentPageBitmap != null) currentPageBitmap.recycle();

        if (slot.isBlankNote || pdfRenderer == null) {
            currentPageBitmap = renderNoteTemplateBitmap(width, height, slot.template);
        } else {
            PdfRenderer.Page page = pdfRenderer.openPage(slot.pdfPageIndex);
            float scale = Math.min((float) width / page.getWidth(), (float) height / page.getHeight());
            int bmpW = Math.round(page.getWidth() * scale);
            int bmpH = Math.round(page.getHeight() * scale);

            currentPageBitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888);
            currentPageBitmap.eraseColor(Color.WHITE);
            page.render(currentPageBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            page.close();
        }

        rebuildInkCacheBitmap();
        pdfLayerView.invalidate();
        NtxEinkBridge.triggerFullGc16Refresh(getContext());
    }

    public File exportAnnotatedPdf(File outputFile) throws Exception {
        flushHardwareStrokesToCache(false);
        saveSidecarAnnotations();
        if (pdfRenderer == null || pageSlots.isEmpty()) return null;
        PdfDocument outDoc = new PdfDocument();

        for (int i = 0; i < pageSlots.size(); i++) {
            PageSlot slot = pageSlots.get(i);
            int w = 612; // Standard US Letter point width fallback for blank note pages
            int h = 792;
            Bitmap pageBmp;

            if (!slot.isBlankNote) {
                PdfRenderer.Page srcPage = pdfRenderer.openPage(slot.pdfPageIndex);
                w = srcPage.getWidth();
                h = srcPage.getHeight();
                pageBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                pageBmp.eraseColor(Color.WHITE);
                srcPage.render(pageBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                srcPage.close();
            } else {
                int viewW = getWidth() > 0 ? getWidth() : 1080;
                int viewH = getHeight() > 0 ? getHeight() : 1380;
                w = viewW;
                h = viewH;
                pageBmp = renderNoteTemplateBitmap(w, h, slot.template);
            }

            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(w, h, i + 1).create();
            PdfDocument.Page outPage = outDoc.startPage(info);
            Canvas c = outPage.getCanvas();
            c.drawBitmap(pageBmp, 0, 0, null);

            if (getWidth() > 0 && getHeight() > 0) {
                float baseScale = Math.min((float) getWidth() / w, (float) getHeight() / h);
                float offsetX = (getWidth() - (w * baseScale)) / 2f;
                float offsetY = (getHeight() - (h * baseScale)) / 2f;

                c.save();
                c.scale(1f / baseScale, 1f / baseScale);
                c.translate(-offsetX, -offsetY);
                for (LayerData layer : slot.layers) {
                    if (!layer.visible) continue;
                    for (StrokeItem s : layer.strokes) {
                        drawSingleStroke(c, s);
                    }
                }
                c.restore();
            }

            outDoc.finishPage(outPage);
            pageBmp.recycle();
        }

        FileOutputStream fos = new FileOutputStream(outputFile);
        outDoc.writeTo(fos);
        outDoc.close();
        fos.close();
        return outputFile;
    }

    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private void drawSingleStroke(Canvas canvas, StrokeItem s) {
        strokePaint.setStyle(Paint.Style.STROKE);
        if (s.isAreaEraser) {
            strokePaint.setXfermode(null);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setColor(Color.WHITE);
            strokePaint.setStrokeWidth(s.strokeWidth);
        } else if (s.isHighlighter) {
            strokePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.MULTIPLY));
            strokePaint.setStrokeCap(Paint.Cap.SQUARE);
            strokePaint.setStrokeJoin(Paint.Join.BEVEL);
            strokePaint.setColor(Color.parseColor("#B8B8B8"));
            strokePaint.setStrokeWidth(s.strokeWidth);
        } else {
            strokePaint.setXfermode(null);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setColor(s.color);
            strokePaint.setStrokeWidth(s.strokeWidth);
        }
        canvas.drawPath(s.path, strokePaint);
    }

    private float toPageX(float screenX) {
        return (screenX - viewOffsetX) / viewScale;
    }

    private float toPageY(float screenY) {
        return (screenY - viewOffsetY) / viewScale;
    }

    private boolean eraseStrokesNear(float pageX, float pageY, float radius) {
        PageSlot slot = getCurrentSlot();
        if (slot == null) return false;
        List<StrokeItem> list = slot.getActiveLayer().strokes;
        if (list.isEmpty()) return false;
        boolean removedAny = false;
        float rSq = radius * radius;

        Iterator<StrokeItem> it = list.iterator();
        while (it.hasNext()) {
            StrokeItem s = it.next();
            if (s.isAreaEraser) continue;
            boolean hit = false;
            for (float[] pt : s.points) {
                float dx = pt[0] - pageX;
                float dy = pt[1] - pageY;
                if ((dx * dx + dy * dy) <= rSq) {
                    hit = true;
                    break;
                }
            }
            if (hit) {
                it.remove();
                removedAny = true;
            }
        }
        if (removedAny) markAnnotationsDirty();
        return removedAny;
    }

    private void selectStrokesInsideLasso(Path lassoPath) {
        selectedStrokes.clear();
        PageSlot slot = getCurrentSlot();
        if (slot == null) {
            if (selectionListener != null) selectionListener.onSelectionChanged(false);
            return;
        }
        List<StrokeItem> list = slot.getActiveLayer().strokes;

        RectF lassoBounds = new RectF();
        lassoPath.computeBounds(lassoBounds, true);
        Region clip = new Region(
            (int) Math.floor(lassoBounds.left),
            (int) Math.floor(lassoBounds.top),
            (int) Math.ceil(lassoBounds.right),
            (int) Math.ceil(lassoBounds.bottom)
        );
        Region lassoRegion = new Region();
        lassoRegion.setPath(lassoPath, clip);

        for (StrokeItem s : list) {
            if (s.isAreaEraser) continue;
            for (float[] pt : s.points) {
                if (lassoRegion.contains(Math.round(pt[0]), Math.round(pt[1]))) {
                    selectedStrokes.add(s);
                    break;
                }
            }
        }

        recomputeSelectionBounds();
        if (selectionListener != null) {
            selectionListener.onSelectionChanged(!selectedStrokes.isEmpty());
        }
        pdfLayerView.invalidate();
    }

    private void applyShapeGeometry(StrokeItem stroke) {
        if (stroke.points.size() < 2) return;
        float[] start = stroke.points.get(0);
        float[] end = stroke.points.get(stroke.points.size() - 1);
        stroke.shapeType = currentShape.name();

        if (currentShape == ShapeMode.LINE) {
            stroke.path.reset();
            stroke.path.moveTo(start[0], start[1]);
            stroke.path.lineTo(end[0], end[1]);
            resamplePathPoints(stroke);
        } else if (currentShape == ShapeMode.RECTANGLE) {
            stroke.path.reset();
            float left = Math.min(start[0], end[0]);
            float top = Math.min(start[1], end[1]);
            float right = Math.max(start[0], end[0]);
            float bottom = Math.max(start[1], end[1]);
            stroke.path.addRect(left, top, right, bottom, Path.Direction.CW);
            resamplePathPoints(stroke);
        } else if (currentShape == ShapeMode.CIRCLE) {
            stroke.path.reset();
            RectF oval = new RectF(
                Math.min(start[0], end[0]),
                Math.min(start[1], end[1]),
                Math.max(start[0], end[0]),
                Math.max(start[1], end[1])
            );
            stroke.path.addOval(oval, Path.Direction.CW);
            resamplePathPoints(stroke);
        }
    }

    private void resamplePathPoints(StrokeItem stroke) {
        stroke.points.clear();
        PathMeasure pm = new PathMeasure(stroke.path, false);
        float len = pm.getLength();
        float[] pos = new float[2];
        for (float d = 0; d <= len; d += 8f) {
            if (pm.getPosTan(d, pos, null)) {
                stroke.points.add(new float[]{pos[0], pos[1]});
            }
        }
    }

    private class PdfLayerView extends View {
        private final Paint lassoBoxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pdfBitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

        public PdfLayerView(Context context) {
            super(context);
            lassoBoxPaint.setStyle(Paint.Style.STROKE);
            lassoBoxPaint.setColor(Color.BLACK);
            lassoBoxPaint.setStrokeWidth(2.5f);
            lassoBoxPaint.setPathEffect(new DashPathEffect(new float[]{12f, 8f}, 0f));
        }

        public void updateContrastFilter(boolean boost) {
            if (boost) {
                float contrast = 1.45f;
                float translate = (-0.5f * contrast + 0.5f) * 255f + 35f;
                ColorMatrix cm = new ColorMatrix(new float[]{
                    contrast, 0, 0, 0, translate,
                    0, contrast, 0, 0, translate,
                    0, 0, contrast, 0, translate,
                    0, 0, 0, 1, 0
                });
                pdfBitmapPaint.setColorFilter(new ColorMatrixColorFilter(cm));
            } else {
                pdfBitmapPaint.setColorFilter(null);
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (!pageSlots.isEmpty()) {
                renderCurrentPage();
            } else {
                rebuildInkCacheBitmap();
            }
        }

        public void invalidatePageRect(RectF pageBounds, int pad) {
            if (pageBounds.isEmpty()) {
                invalidate();
                return;
            }
            float left = pageBounds.left * viewScale + viewOffsetX;
            float top = pageBounds.top * viewScale + viewOffsetY;
            float right = pageBounds.right * viewScale + viewOffsetX;
            float bottom = pageBounds.bottom * viewScale + viewOffsetY;

            Rect dirty = new Rect(
                Math.max(0, (int) left - pad),
                Math.max(0, (int) top - pad),
                Math.min(getWidth(), (int) right + pad),
                Math.min(getHeight(), (int) bottom + pad)
            );
            try {
                Method m = View.class.getMethod("invalidate", Rect.class);
                m.invoke(this, dirty);
            } catch (Exception e) {
                invalidate(dirty);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(Color.WHITE);
            canvas.save();
            canvas.translate(viewOffsetX, viewOffsetY);
            canvas.scale(viewScale, viewScale);

            if (currentPageBitmap != null) {
                float left = (getWidth() - currentPageBitmap.getWidth()) / 2f;
                float top = (getHeight() - currentPageBitmap.getHeight()) / 2f;
                PageSlot slot = getCurrentSlot();
                Paint p = (slot != null && slot.isBlankNote) ? null : pdfBitmapPaint;
                canvas.drawBitmap(currentPageBitmap, left, top, p);
            }
            if (cachedInkBitmap != null) {
                canvas.drawBitmap(cachedInkBitmap, 0f, 0f, null);
            }

            if (!selectedStrokes.isEmpty() && !selectionBounds.isEmpty()) {
                lassoBoxPaint.setStrokeWidth(2.5f / viewScale);
                canvas.drawRect(selectionBounds, lassoBoxPaint);
            }
            canvas.restore();
        }
    }

    private class HardwareInkOverlay extends HandwrittenView implements SurfaceHolder.Callback, Surface.OnTouchListener {
        private Surface ntxSurface;
        private Canvas ntxCanvas;

        public HardwareInkOverlay(Context context) {
            super(context);
            getHolder().addCallback(this);
            setFocusable(true);
            requestFocus();
        }

        @Override
        public void surfaceCreated(SurfaceHolder holder) {
            ntxSurface = holder.getSurface();
            if (ntxSurface != null) {
                NtxEinkBridge.grantNtxEinkPermission(getContext(), true);
                ntxCanvas = ntxSurface.startHandwritten();
                ntxSurface.setRubberWidth(0);
                ntxSurface.setRubberEnabled(false);
                ntxSurface.setOnTouchListener(this);
                ntxSurface.setHandwrittenAutoStrokeEnabled(false);
                ntxSurface.setDrawMode(0);
                updatePenHardwareState();
                setRefreshMode(NtxEinkBridge.MODE_RECT_DU);
            }
        }

        public void clearHardwareSurface() {
            if (ntxSurface != null) {
                ntxSurface.clearHandwrittenCanvas();
            }
        }

        public void updatePenHardwareState() {
            if (ntxSurface == null) return;
            PageSlot slot = getCurrentSlot();
            boolean layerLockedOrHidden = (slot != null && !slot.getActiveLayer().visible);
            if (layerLockedOrHidden) {
                ntxSurface.suspendHandWrite(true);
                return;
            }

            int scaledHwWidth = Math.max(1, Math.round(penThickness * viewScale));
            switch (currentTool) {
                case FOUNTAIN_PEN:
                    ntxSurface.setPenType(1);
                    ntxSurface.setHandwrittenStrokeWidth(scaledHwWidth);
                    ntxSurface.setMaxStrokeWidthWhenUsingPressure(scaledHwWidth + 2);
                    ntxSurface.setGreyPaint(hardwareGreyIndex);
                    ntxSurface.suspendHandWrite(false);
                    break;
                case BALLPOINT_PEN:
                    ntxSurface.setPenType(0);
                    ntxSurface.setHandwrittenStrokeWidth(scaledHwWidth);
                    ntxSurface.setMaxStrokeWidthWhenUsingPressure(-1);
                    ntxSurface.setGreyPaint(hardwareGreyIndex);
                    ntxSurface.suspendHandWrite(false);
                    break;
                case HIGHLIGHTER:
                    ntxSurface.setPenType(2);
                    int hlWidth = Math.round(((penThickness + 7) * 2.5f) * viewScale);
                    ntxSurface.setHandwrittenStrokeWidth(hlWidth);
                    ntxSurface.setMaxStrokeWidthWhenUsingPressure(hlWidth);
                    ntxSurface.setGreyPaint(10);
                    ntxSurface.suspendHandWrite(false);
                    break;
                case AREA_ERASER:
                    ntxSurface.setPenType(0);
                    ntxSurface.setHandwrittenStrokeWidth(Math.round(26 * viewScale));
                    ntxSurface.setMaxStrokeWidthWhenUsingPressure(-1);
                    ntxSurface.setGreyPaint(5);
                    ntxSurface.suspendHandWrite(false);
                    break;
                case LASSO_SELECT:
                    ntxSurface.setPenType(0);
                    ntxSurface.setMaxStrokeWidthWhenUsingPressure(-1);
                    ntxSurface.setHandwrittenStrokeWidth(6);
                    ntxSurface.setGreyPaint(8);
                    ntxSurface.suspendHandWrite(!selectedStrokes.isEmpty());
                    break;
                case STROKE_ERASER:
                    ntxSurface.suspendHandWrite(true);
                    break;
            }
        }

        @Override
        public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {}

        @Override
        public void surfaceDestroyed(SurfaceHolder holder) {
            if (ntxSurface != null && ntxSurface == holder.getSurface()) {
                ntxSurface.stopHandwritten(ntxCanvas);
                ntxSurface = null;
            }
        }

        @Override
        public boolean onTouch(int i2, int i3, int i4, float f2, int i5) {
            return false;
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            int toolType = event.getToolType(0);

            if (toolType == MotionEvent.TOOL_TYPE_FINGER) {
                handleFingerTouchAndSwipe(event);
                return true;
            }

            if (toolType != MotionEvent.TOOL_TYPE_STYLUS && toolType != MotionEvent.TOOL_TYPE_ERASER) {
                return false;
            }

            PageSlot slot = getCurrentSlot();
            if (slot == null || !slot.getActiveLayer().visible) {
                return true;
            }

            Point offset = NtxEinkBridge.getDigitizerOffset();
            float sx = event.getX() + (offset.x / 6f);
            float sy = event.getY() + (offset.y / 6f);
            float px = toPageX(sx);
            float py = toPageY(sy);

            boolean isTailEraser = (toolType == MotionEvent.TOOL_TYPE_ERASER)
                || ((event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0)
                || ((event.getButtonState() & MotionEvent.BUTTON_STYLUS_SECONDARY) != 0);

            if (currentTool == ToolMode.STROKE_ERASER || isTailEraser) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    isStylusDown = true;
                    // Immediately suspend hardware ink so flipping to the tail eraser never leaves a ghost pen line
                    if (ntxSurface != null) {
                        ntxSurface.suspendHandWrite(true);
                    }
                    flushHardwareStrokesToCache(false);
                }
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                    if (eraseStrokesNear(px, py, 26f / viewScale)) {
                        rebuildInkCacheBitmap();
                        pdfLayerView.invalidate();
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    isStylusDown = false;
                    // Restore normal pen hardware state for the next nib down-stroke
                    updatePenHardwareState();
                    NtxEinkBridge.triggerFullGc16Refresh(getContext());
                }
                return true;
            }

            if (currentTool == ToolMode.LASSO_SELECT) {
                return handleLassoStylus(event, px, py);
            }

            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    isStylusDown = true;
                    refreshHandler.removeCallbacks(batchCommitRunnable);
                    refreshHandler.removeCallbacks(idleCleanupRunnable);
                    activeStroke = new StrokeItem();
                    activeStroke.isAreaEraser = (currentTool == ToolMode.AREA_ERASER);
                    activeStroke.isHighlighter = (currentTool == ToolMode.HIGHLIGHTER);
                    activeStroke.color = penColor;
                    if (activeStroke.isAreaEraser) {
                        activeStroke.strokeWidth = 28f;
                    } else if (activeStroke.isHighlighter) {
                        activeStroke.strokeWidth = (penThickness + 7f) * 2.5f;
                    } else {
                        activeStroke.strokeWidth = penThickness;
                    }
                    activeStroke.path.moveTo(px, py);
                    activeStroke.points.add(new float[]{px, py});
                    return true;

                case MotionEvent.ACTION_MOVE:
                    if (activeStroke != null) {
                        for (int i = 0; i < event.getHistorySize(); i++) {
                            float hx = toPageX(event.getHistoricalX(i) + (offset.x / 6f));
                            float hy = toPageY(event.getHistoricalY(i) + (offset.y / 6f));
                            activeStroke.points.add(new float[]{hx, hy});
                            if (currentShape == ShapeMode.FREEHAND) activeStroke.path.lineTo(hx, hy);
                        }
                        activeStroke.points.add(new float[]{px, py});
                        if (currentShape == ShapeMode.FREEHAND) {
                            activeStroke.path.lineTo(px, py);
                        }
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isStylusDown = false;
                    StrokeItem finished = activeStroke;
                    activeStroke = null;
                    if (finished != null) {
                        slot.getActiveLayer().strokes.add(finished);
                        slot.redoStack.clear();
                        markAnnotationsDirty();

                        if (!finished.isAreaEraser && currentShape != ShapeMode.FREEHAND) {
                            applyShapeGeometry(finished);
                            unbakedHardwareStrokes.add(finished);
                            flushHardwareStrokesToCache(true);
                        } else {
                            unbakedHardwareStrokes.add(finished);
                            refreshHandler.postDelayed(batchCommitRunnable, BATCH_COMMIT_DELAY_MS);
                        }
                    }

                    refreshHandler.postDelayed(idleCleanupRunnable, IDLE_GC16_DELAY_MS);
                    return true;
            }
            return super.dispatchTouchEvent(event);
        }

        private boolean handleLassoStylus(MotionEvent event, float px, float py) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    isStylusDown = true;
                    flushHardwareStrokesToCache(false);
                    refreshHandler.removeCallbacks(idleCleanupRunnable);
                    if (!selectedStrokes.isEmpty() && selectionBounds.contains(px, py)) {
                        isDraggingSelection = true;
                        lastLassoDragX = px;
                        lastLassoDragY = py;
                        if (ntxSurface != null) ntxSurface.suspendHandWrite(true);
                    } else {
                        clearLassoSelection();
                        isDraggingSelection = false;
                        if (ntxSurface != null) ntxSurface.suspendHandWrite(false);
                        activeStroke = new StrokeItem();
                        activeStroke.path.moveTo(px, py);
                        activeStroke.points.add(new float[]{px, py});
                    }
                    return true;

                case MotionEvent.ACTION_MOVE:
                    if (isDraggingSelection) {
                        float dx = px - lastLassoDragX;
                        float dy = py - lastLassoDragY;
                        lastLassoDragX = px;
                        lastLassoDragY = py;
                        for (StrokeItem s : selectedStrokes) {
                            s.path.offset(dx, dy);
                            for (float[] pt : s.points) {
                                pt[0] += dx;
                                pt[1] += dy;
                            }
                        }
                        selectionBounds.offset(dx, dy);
                        rebuildInkCacheBitmap();
                        pdfLayerView.invalidate();
                    } else if (activeStroke != null) {
                        activeStroke.path.lineTo(px, py);
                        activeStroke.points.add(new float[]{px, py});
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isStylusDown = false;
                    if (isDraggingSelection) {
                        isDraggingSelection = false;
                        markAnnotationsDirty();
                        rebuildInkCacheBitmap();
                        pdfLayerView.invalidate();
                        NtxEinkBridge.triggerFullGc16Refresh(getContext());
                    } else if (activeStroke != null) {
                        activeStroke.path.close();
                        if (ntxSurface != null) {
                            ntxSurface.clearHandwrittenCanvas();
                        }
                        selectStrokesInsideLasso(activeStroke.path);
                        activeStroke = null;
                        if (ntxSurface != null) {
                            ntxSurface.suspendHandWrite(!selectedStrokes.isEmpty());
                        }
                        NtxEinkBridge.triggerFullGc16Refresh(getContext());
                    }
                    return true;
            }
            return true;
        }

        private void handleFingerTouchAndSwipe(MotionEvent event) {
            int action = event.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    fingerId1 = event.getPointerId(0);
                    fingerId2 = -1;
                    hadMultiTouch = false;
                    downFingerX = event.getX(0);
                    downFingerY = event.getY(0);
                    oldX1 = downFingerX;
                    oldY1 = downFingerY;
                    break;

                case MotionEvent.ACTION_POINTER_DOWN:
                    if (fingerId1 != -1 && fingerId2 == -1) {
                        hadMultiTouch = true;
                        flushHardwareStrokesToCache(false);
                        int idx = event.getActionIndex();
                        fingerId2 = event.getPointerId(idx);
                        int i1 = event.findPointerIndex(fingerId1);
                        if (i1 != -1) {
                            oldX1 = event.getX(i1);
                            oldY1 = event.getY(i1);
                        }
                        oldX2 = event.getX(idx);
                        oldY2 = event.getY(idx);
                    }
                    break;

                case MotionEvent.ACTION_MOVE:
                    if (fingerId1 != -1 && fingerId2 != -1) {
                        int i1 = event.findPointerIndex(fingerId1);
                        int i2 = event.findPointerIndex(fingerId2);
                        if (i1 != -1 && i2 != -1) {
                            float nx1 = event.getX(i1);
                            float ny1 = event.getY(i1);
                            float nx2 = event.getX(i2);
                            float ny2 = event.getY(i2);

                            float oldDist = (float) Math.hypot(oldX2 - oldX1, oldY2 - oldY1);
                            float newDist = (float) Math.hypot(nx2 - nx1, ny2 - ny1);

                            if (oldDist > 20f && newDist > 20f) {
                                float scaleFactor = newDist / oldDist;
                                float nextScale = Math.max(1.0f, Math.min(4.0f, viewScale * scaleFactor));
                                float actualFactor = nextScale / viewScale;

                                float oldMidX = (oldX1 + oldX2) / 2f;
                                float oldMidY = (oldY1 + oldY2) / 2f;
                                float newMidX = (nx1 + nx2) / 2f;
                                float newMidY = (ny1 + ny2) / 2f;

                                viewOffsetX = newMidX - (oldMidX - viewOffsetX) * actualFactor;
                                viewOffsetY = newMidY - (oldMidY - viewOffsetY) * actualFactor;
                                viewScale = nextScale;

                                if (viewScale <= 1.01f) {
                                    viewScale = 1.0f;
                                    viewOffsetX = 0f;
                                    viewOffsetY = 0f;
                                }
                                pdfLayerView.invalidate();
                            }

                            oldX1 = nx1;
                            oldY1 = ny1;
                            oldX2 = nx2;
                            oldY2 = ny2;
                        }
                    }
                    break;

                case MotionEvent.ACTION_POINTER_UP:
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (hadMultiTouch && fingerId2 != -1) {
                        updatePenHardwareState();
                        pdfLayerView.invalidate();
                        NtxEinkBridge.triggerFullGc16Refresh(getContext());
                    } else if (!hadMultiTouch && action == MotionEvent.ACTION_UP && viewScale == 1.0f && fingerId1 != -1) {
                        int idx = event.findPointerIndex(fingerId1);
                        if (idx != -1) {
                            float dx = event.getX(idx) - downFingerX;
                            float dy = event.getY(idx) - downFingerY;
                            if (Math.abs(dx) > 130f && Math.abs(dx) > Math.abs(dy) * 1.8f) {
                                if (dx < 0) {
                                    nextPage();
                                } else {
                                    prevPage();
                                }
                            }
                        }
                    }
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        fingerId1 = -1;
                        fingerId2 = -1;
                        hadMultiTouch = false;
                    }
                    break;
            }
        }
    }
}