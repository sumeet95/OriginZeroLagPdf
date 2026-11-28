package com.sumeet.originpdf;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MainActivity extends Activity {

    private PdfAnnotatorView annotatorView;
    private TextView pageIndicator;
    private LinearLayout subToolbar;
    private LinearLayout layerToolbar;
    private LinearLayout layerButtonsContainer;
    private Button btnDelLayer;
    private LinearLayout lassoToolbar;

    private Button btnPenType;
    private Button btnHighlighter;
    private Button btnEraser;
    private Button btnLasso;
    private Button btnShape;
    private Button btnLayers;
    private Button btnContrast;

    private boolean isFountain = true;
    private boolean isStrokeEraser = true;
    private int selectedWidthIdx = 1;
    private int selectedShadeIdx = 0;

    private final float[] WIDTH_PRESETS = {2f, 4f, 7f, 11f, 16f};
    private final String[] WIDTH_LABELS = {"XS", "S", "M", "L", "XL"};
    private final int[] SHADE_COLORS = {
        Color.BLACK,
        Color.parseColor("#444444"),
        Color.parseColor("#777777"),
        Color.parseColor("#AAAAAA")
    };
    private final int[] NTX_GREY_MAP = {0, 5, 9, 12};
    private final String[] SHADE_LABELS = {"Blk", "DkG", "MdG", "LtG"};

    private final List<Button> widthButtons = new ArrayList<>();
    private final List<Button> shadeButtons = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        NtxEinkBridge.grantNtxEinkPermission(this, true);

        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            }, 1);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        // Full-Width E-Ink Icon + Label Toolbar
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(6, 6, 6, 6);
        toolbar.setBackgroundColor(Color.parseColor("#F7F7F7"));

        Button btnOpen = makeTopBtn("File", EinkIconDrawable.IconType.FILE, 1.0f);
        btnPenType = makeTopBtn("Pen", EinkIconDrawable.IconType.FOUNTAIN_PEN, 1.05f);
        btnHighlighter = makeTopBtn("Mark", EinkIconDrawable.IconType.HIGHLIGHTER, 1.0f);
        btnEraser = makeTopBtn("Erase", EinkIconDrawable.IconType.ERASER_STROKE, 1.05f);
        btnLasso = makeTopBtn("Lasso", EinkIconDrawable.IconType.LASSO, 1.05f);
        btnShape = makeTopBtn("Free", EinkIconDrawable.IconType.SHAPE_FREE, 1.0f);
        btnLayers = makeTopBtn("L1", EinkIconDrawable.IconType.LAYERS, 0.9f);
        Button btnAddPage = makeTopBtn("+Pg", EinkIconDrawable.IconType.ADD_PAGE, 0.9f);
        Button btnUndo = makeTopBtn("Undo", EinkIconDrawable.IconType.UNDO, 0.95f);
        Button btnRedo = makeTopBtn("Redo", EinkIconDrawable.IconType.REDO, 0.95f);
        Button btnRefresh = makeTopBtn("Ref", EinkIconDrawable.IconType.REFRESH, 0.9f);
        Button btnClearAll = makeTopBtn("Clr", EinkIconDrawable.IconType.CLEAR_PAGE, 0.9f);
        btnContrast = makeTopBtn("Bold", EinkIconDrawable.IconType.CONTRAST, 0.95f);

        pageIndicator = new TextView(this);
        pageIndicator.setText("0/0");
        pageIndicator.setTextColor(Color.BLACK);
        pageIndicator.setTypeface(null, Typeface.BOLD);
        pageIndicator.setTextSize(10f);
        pageIndicator.setGravity(Gravity.CENTER);
        pageIndicator.setSingleLine(true);
        LinearLayout.LayoutParams pageLp = new LinearLayout.LayoutParams(
            0, dpToPx(46), 1.1f);
        pageLp.setMargins(2, 0, 2, 0);
        pageIndicator.setLayoutParams(pageLp);

        Button btnSave = makeTopBtn("Save", EinkIconDrawable.IconType.SAVE, 1.0f);

        toolbar.addView(btnOpen);
        toolbar.addView(btnPenType);
        toolbar.addView(btnHighlighter);
        toolbar.addView(btnEraser);
        toolbar.addView(btnLasso);
        toolbar.addView(btnShape);
        toolbar.addView(btnLayers);
        toolbar.addView(btnAddPage);
        toolbar.addView(btnUndo);
        toolbar.addView(btnRedo);
        toolbar.addView(btnRefresh);
        toolbar.addView(btnClearAll);
        toolbar.addView(btnContrast);
        toolbar.addView(pageIndicator);
        toolbar.addView(btnSave);

        View divider1 = new View(this);
        divider1.setBackgroundColor(Color.BLACK);

        // Pen Thickness + Shade Sub-Toolbar
        subToolbar = new LinearLayout(this);
        subToolbar.setOrientation(LinearLayout.HORIZONTAL);
        subToolbar.setGravity(Gravity.CENTER_VERTICAL);
        subToolbar.setPadding(12, 6, 12, 6);
        subToolbar.setBackgroundColor(Color.parseColor("#F4F4F4"));
        subToolbar.setVisibility(View.GONE);

        TextView lblSize = new TextView(this);
        lblSize.setText("Size: ");
        lblSize.setTextColor(Color.BLACK);
        lblSize.setTextSize(12f);
        subToolbar.addView(lblSize);

        for (int i = 0; i < WIDTH_PRESETS.length; i++) {
            final int idx = i;
            Button wb = makeBtn(WIDTH_LABELS[i]);
            wb.setOnClickListener(v -> {
                selectedWidthIdx = idx;
                annotatorView.setPenThickness(WIDTH_PRESETS[idx]);
                refreshSubToolbarSelection();
            });
            widthButtons.add(wb);
            subToolbar.addView(wb);
        }

        TextView lblShade = new TextView(this);
        lblShade.setText("   Shade: ");
        lblShade.setTextColor(Color.BLACK);
        lblShade.setTextSize(12f);
        subToolbar.addView(lblShade);

        for (int i = 0; i < SHADE_COLORS.length; i++) {
            final int idx = i;
            Button sb = makeBtn(SHADE_LABELS[i]);
            sb.setOnClickListener(v -> {
                selectedShadeIdx = idx;
                annotatorView.setPenShade(SHADE_COLORS[idx], NTX_GREY_MAP[idx]);
                refreshSubToolbarSelection();
            });
            shadeButtons.add(sb);
            subToolbar.addView(sb);
        }

        Button btnClearPage = makeBtn("Clear Layer");
        btnClearPage.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                .setTitle("Clear Active Layer Strokes?")
                .setPositiveButton("Clear", (d, w) -> annotatorView.clearCurrentPageStrokes())
                .setNegativeButton("Cancel", null)
                .show();
        });
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clearParams.leftMargin = 16;
        subToolbar.addView(btnClearPage, clearParams);

        // Annotation Layers Bar
        layerToolbar = new LinearLayout(this);
        layerToolbar.setOrientation(LinearLayout.HORIZONTAL);
        layerToolbar.setGravity(Gravity.CENTER_VERTICAL);
        layerToolbar.setPadding(12, 6, 12, 6);
        layerToolbar.setBackgroundColor(Color.parseColor("#EFEFEF"));
        layerToolbar.setVisibility(View.GONE);

        TextView lblLayers = new TextView(this);
        lblLayers.setText("Layers: ");
        lblLayers.setTextColor(Color.BLACK);
        lblLayers.setTextSize(12f);
        layerToolbar.addView(lblLayers);

        layerButtonsContainer = new LinearLayout(this);
        layerButtonsContainer.setOrientation(LinearLayout.HORIZONTAL);
        layerToolbar.addView(layerButtonsContainer);

        Button btnNewLayer = makeBtn("+Layer");
        btnNewLayer.setOnClickListener(v -> annotatorView.addLayerToCurrentPage());
        LinearLayout.LayoutParams nlParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlParams.leftMargin = 12;
        layerToolbar.addView(btnNewLayer, nlParams);

        btnDelLayer = makeBtn("-Layer");
        btnDelLayer.setVisibility(View.GONE);
        btnDelLayer.setOnClickListener(v -> {
            PdfAnnotatorView.PageSlot slot = annotatorView.getCurrentSlot();
            if (slot == null || slot.layers.size() <= 1) return;
            final int targetIdx = slot.activeLayerIndex;
            new AlertDialog.Builder(this)
                .setTitle("Delete Layer " + (targetIdx + 1) + "?")
                .setMessage("This permanently removes Layer " + (targetIdx + 1) + " and its strokes on this page.")
                .setPositiveButton("Delete", (d, w) -> annotatorView.removeLayerFromCurrentPage(targetIdx))
                .setNegativeButton("Cancel", null)
                .show();
        });
        LinearLayout.LayoutParams dlParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dlParams.leftMargin = 8;
        layerToolbar.addView(btnDelLayer, dlParams);

        Button btnResetZoom = makeBtn("100% Zoom");
        btnResetZoom.setOnClickListener(v -> annotatorView.resetZoom());
        LinearLayout.LayoutParams rzParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rzParams.leftMargin = 16;
        layerToolbar.addView(btnResetZoom, rzParams);

        // Lasso Selection Floating Action Bar
        lassoToolbar = new LinearLayout(this);
        lassoToolbar.setOrientation(LinearLayout.HORIZONTAL);
        lassoToolbar.setGravity(Gravity.CENTER_VERTICAL);
        lassoToolbar.setPadding(12, 6, 12, 6);
        lassoToolbar.setBackgroundColor(Color.parseColor("#EAEAEA"));
        lassoToolbar.setVisibility(View.GONE);

        TextView lblLassoHint = new TextView(this);
        lblLassoHint.setText("Selection (Drag inside box):  ");
        lblLassoHint.setTextColor(Color.BLACK);
        lblLassoHint.setTextSize(12f);
        Button btnLassoCopy = makeBtn("Duplicate");
        Button btnLassoDelete = makeBtn("Delete");
        Button btnLassoDone = makeBtn("Done");

        lassoToolbar.addView(lblLassoHint);
        lassoToolbar.addView(btnLassoCopy);
        lassoToolbar.addView(btnLassoDelete);
        lassoToolbar.addView(btnLassoDone);

        annotatorView = new PdfAnnotatorView(this);
        annotatorView.setSelectionStateListener(hasSelection -> {
            lassoToolbar.setVisibility(hasSelection ? View.VISIBLE : View.GONE);
        });
        annotatorView.setPageStateListener((curIdx, total, slot) -> {
            int cur = total > 0 ? curIdx + 1 : 0;
            String suffix = (slot != null && slot.isBlankNote) ? "*" : "";
            pageIndicator.setText(cur + "/" + total + suffix);
            if (slot != null) {
                btnLayers.setText("L" + (slot.activeLayerIndex + 1));
                rebuildLayerToolbar(slot);
            }
        });

        root.addView(toolbar, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(divider1, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 2));
        root.addView(subToolbar, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(layerToolbar, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(lassoToolbar, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(annotatorView, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        updateToolHighlights();
        refreshSubToolbarSelection();

        btnOpen.setOnClickListener(v -> showBuiltInPdfPicker());

        btnPenType.setOnClickListener(v -> {
            layerToolbar.setVisibility(View.GONE);
            PdfAnnotatorView.ToolMode cur = annotatorView.getToolMode();
            if (cur == PdfAnnotatorView.ToolMode.FOUNTAIN_PEN || cur == PdfAnnotatorView.ToolMode.BALLPOINT_PEN) {
                isFountain = !isFountain;
                subToolbar.setVisibility(View.VISIBLE);
            } else {
                subToolbar.setVisibility(subToolbar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            }
            annotatorView.setToolMode(isFountain ? PdfAnnotatorView.ToolMode.FOUNTAIN_PEN : PdfAnnotatorView.ToolMode.BALLPOINT_PEN);
            btnPenType.setText(isFountain ? "Pen" : "Ball");
            setButtonIconType(btnPenType, isFountain ? EinkIconDrawable.IconType.FOUNTAIN_PEN : EinkIconDrawable.IconType.BALLPOINT_PEN);
            updateToolHighlights();
        });

        btnHighlighter.setOnClickListener(v -> {
            layerToolbar.setVisibility(View.GONE);
            if (annotatorView.getToolMode() == PdfAnnotatorView.ToolMode.HIGHLIGHTER) {
                subToolbar.setVisibility(subToolbar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            }
            annotatorView.setToolMode(PdfAnnotatorView.ToolMode.HIGHLIGHTER);
            updateToolHighlights();
        });

        btnEraser.setOnClickListener(v -> {
            subToolbar.setVisibility(View.GONE);
            layerToolbar.setVisibility(View.GONE);
            PdfAnnotatorView.ToolMode cur = annotatorView.getToolMode();
            if (cur == PdfAnnotatorView.ToolMode.STROKE_ERASER || cur == PdfAnnotatorView.ToolMode.AREA_ERASER) {
                isStrokeEraser = !isStrokeEraser;
            }
            annotatorView.setToolMode(isStrokeEraser ? PdfAnnotatorView.ToolMode.STROKE_ERASER : PdfAnnotatorView.ToolMode.AREA_ERASER);
            btnEraser.setText(isStrokeEraser ? "Erase" : "Area");
            setButtonIconType(btnEraser, isStrokeEraser ? EinkIconDrawable.IconType.ERASER_STROKE : EinkIconDrawable.IconType.ERASER_AREA);
            updateToolHighlights();
        });

        btnLasso.setOnClickListener(v -> {
            subToolbar.setVisibility(View.GONE);
            layerToolbar.setVisibility(View.GONE);
            annotatorView.setToolMode(PdfAnnotatorView.ToolMode.LASSO_SELECT);
            updateToolHighlights();
        });

        btnLassoCopy.setOnClickListener(v -> annotatorView.duplicateLassoSelection());
        btnLassoDelete.setOnClickListener(v -> annotatorView.deleteLassoSelection());
        btnLassoDone.setOnClickListener(v -> annotatorView.clearLassoSelection());

        btnShape.setOnClickListener(v -> {
            PdfAnnotatorView.ShapeMode[] shapes = PdfAnnotatorView.ShapeMode.values();
            int nextIdx = (annotatorView.getShapeMode().ordinal() + 1) % shapes.length;
            PdfAnnotatorView.ShapeMode next = shapes[nextIdx];
            annotatorView.setShapeMode(next);
            switch (next) {
                case FREEHAND:
                    btnShape.setText("Free");
                    setButtonIconType(btnShape, EinkIconDrawable.IconType.SHAPE_FREE);
                    break;
                case LINE:
                    btnShape.setText("Line");
                    setButtonIconType(btnShape, EinkIconDrawable.IconType.SHAPE_LINE);
                    break;
                case RECTANGLE:
                    btnShape.setText("Rect");
                    setButtonIconType(btnShape, EinkIconDrawable.IconType.SHAPE_RECT);
                    break;
                case CIRCLE:
                    btnShape.setText("Oval");
                    setButtonIconType(btnShape, EinkIconDrawable.IconType.SHAPE_OVAL);
                    break;
            }
            styleButton(btnShape, next != PdfAnnotatorView.ShapeMode.FREEHAND);
        });

        btnLayers.setOnClickListener(v -> {
            subToolbar.setVisibility(View.GONE);
            boolean show = layerToolbar.getVisibility() != View.VISIBLE;
            layerToolbar.setVisibility(show ? View.VISIBLE : View.GONE);
            styleButton(btnLayers, show);
        });

        btnAddPage.setOnClickListener(v -> showInsertPageDialog());

        btnUndo.setOnClickListener(v -> annotatorView.undoLastStroke());
        btnRedo.setOnClickListener(v -> annotatorView.redoLastStroke());
        btnRefresh.setOnClickListener(v -> annotatorView.flushAndFullRefresh());
        btnClearAll.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                .setTitle("Clear All Annotations on Page?")
                .setMessage("This removes all strokes across all layers on the current page.")
                .setPositiveButton("Clear Page", (d, w) -> annotatorView.clearAllLayersOnCurrentPage())
                .setNegativeButton("Cancel", null)
                .show();
        });
        btnContrast.setOnClickListener(v -> {
            boolean boosted = annotatorView.toggleHighContrastPdf();
            styleButton(btnContrast, boosted);
        });
        btnSave.setOnClickListener(v -> exportPdf());

        if (getIntent() != null && getIntent().getData() != null) {
            loadFromUri(getIntent().getData());
        } else {
            List<File> pdfs = findAllPdfs();
            if (!pdfs.isEmpty()) {
                openLocalFile(pdfs.get(0));
            }
        }
    }

    private void setButtonIconType(Button b, EinkIconDrawable.IconType type) {
        Drawable[] drawables = b.getCompoundDrawables();
        if (drawables != null && drawables[1] instanceof EinkIconDrawable) {
            ((EinkIconDrawable) drawables[1]).setIconType(type);
        }
    }

    private void showInsertPageDialog() {
        PdfAnnotatorView.PageSlot current = annotatorView.getCurrentSlot();
        List<String> options = new ArrayList<>();
        options.add("Insert Blank Note Page");
        options.add("Insert Ruled Note Page");
        options.add("Insert Dot-Grid Note Page");
        if (current != null && current.isBlankNote && annotatorView.getPageCount() > 1) {
            options.add("Delete Current Inserted Note Page");
        }

        new AlertDialog.Builder(this)
            .setTitle("Note Pages")
            .setItems(options.toArray(new String[0]), (dialog, which) -> {
                if (which == 0) {
                    annotatorView.insertBlankNotePageAfterCurrent(PdfAnnotatorView.NoteTemplate.BLANK);
                } else if (which == 1) {
                    annotatorView.insertBlankNotePageAfterCurrent(PdfAnnotatorView.NoteTemplate.RULED);
                } else if (which == 2) {
                    annotatorView.insertBlankNotePageAfterCurrent(PdfAnnotatorView.NoteTemplate.DOT_GRID);
                } else if (which == 3) {
                    annotatorView.deleteCurrentBlankNotePage();
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void rebuildLayerToolbar(PdfAnnotatorView.PageSlot slot) {
        layerButtonsContainer.removeAllViews();
        for (int i = 0; i < slot.layers.size(); i++) {
            final int layerIdx = i;
            PdfAnnotatorView.LayerData layer = slot.layers.get(i);
            boolean isActive = (i == slot.activeLayerIndex);

            String label = "L" + (i + 1) + (layer.visible ? "" : " [Off]");
            Button lb = makeBtn(label);
            styleButton(lb, isActive);
            lb.setOnClickListener(v -> annotatorView.selectLayer(layerIdx));

            Button eyeBtn = makeBtn(layer.visible ? "Hide" : "Show");
            styleButton(eyeBtn, !layer.visible);
            eyeBtn.setOnClickListener(v -> annotatorView.toggleLayerVisibility(layerIdx));

            layerButtonsContainer.addView(lb);
            layerButtonsContainer.addView(eyeBtn);
        }
        if (btnDelLayer != null) {
            btnDelLayer.setVisibility(slot.layers.size() > 1 ? View.VISIBLE : View.GONE);
        }
    }

    private void updateToolHighlights() {
        PdfAnnotatorView.ToolMode m = annotatorView.getToolMode();
        styleButton(btnPenType, m == PdfAnnotatorView.ToolMode.FOUNTAIN_PEN || m == PdfAnnotatorView.ToolMode.BALLPOINT_PEN);
        styleButton(btnHighlighter, m == PdfAnnotatorView.ToolMode.HIGHLIGHTER);
        styleButton(btnEraser, m == PdfAnnotatorView.ToolMode.STROKE_ERASER || m == PdfAnnotatorView.ToolMode.AREA_ERASER);
        styleButton(btnLasso, m == PdfAnnotatorView.ToolMode.LASSO_SELECT);
    }

    private void refreshSubToolbarSelection() {
        for (int i = 0; i < widthButtons.size(); i++) {
            styleButton(widthButtons.get(i), i == selectedWidthIdx);
        }
        for (int i = 0; i < shadeButtons.size(); i++) {
            styleButton(shadeButtons.get(i), i == selectedShadeIdx);
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void styleButton(Button b, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpToPx(5));
        bg.setStroke(dpToPx(1), Color.BLACK);
        if (active) {
            bg.setColor(Color.BLACK);
            b.setTextColor(Color.WHITE);
            b.setTypeface(null, Typeface.BOLD);
        } else {
            bg.setColor(Color.WHITE);
            b.setTextColor(Color.BLACK);
            b.setTypeface(null, Typeface.NORMAL);
        }
        b.setBackground(bg);

        Drawable[] drawables = b.getCompoundDrawables();
        if (drawables != null && drawables[1] instanceof EinkIconDrawable) {
            ((EinkIconDrawable) drawables[1]).setActive(active);
        }
    }

    private Button makeTopBtn(String label, EinkIconDrawable.IconType iconType, float weight) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(8.5f);
        b.setAllCaps(false);
        b.setSingleLine(true);
        b.setGravity(Gravity.CENTER);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(1, dpToPx(3), 1, dpToPx(2));

        EinkIconDrawable icon = new EinkIconDrawable(iconType, dpToPx(18));
        b.setCompoundDrawablesWithIntrinsicBounds(null, icon, null, null);
        b.setCompoundDrawablePadding(dpToPx(1));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            0, dpToPx(46), weight);
        lp.setMargins(2, 0, 2, 0);
        b.setLayoutParams(lp);
        styleButton(b, false);
        return b;
    }

    private Button makeBtn(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(11f);
        b.setAllCaps(false);
        b.setSingleLine(true);
        b.setGravity(Gravity.CENTER);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dpToPx(10), dpToPx(6), dpToPx(10), dpToPx(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dpToPx(36));
        lp.setMargins(dpToPx(3), 0, dpToPx(3), 0);
        b.setLayoutParams(lp);
        styleButton(b, false);
        return b;
    }

    private List<File> findAllPdfs() {
        List<File> results = new ArrayList<>();
        File[] roots = new File[]{
            Environment.getExternalStorageDirectory(),
            new File("/storage/sdcard1")
        };
        for (File r : roots) {
            scanDirForPdfs(r, results, 0);
        }
        Collections.sort(results, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return results;
    }

    private void scanDirForPdfs(File dir, List<File> out, int depth) {
        if (dir == null || !dir.exists() || !dir.isDirectory() || depth > 3) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory() && !f.getName().startsWith(".")) {
                scanDirForPdfs(f, out, depth + 1);
            } else if (f.isFile() && f.getName().toLowerCase().endsWith(".pdf")) {
                out.add(f);
            }
        }
    }

    private void showBuiltInPdfPicker() {
        List<File> pdfs = findAllPdfs();
        if (pdfs.isEmpty()) {
            Toast.makeText(this, "No PDF files found on device.", Toast.LENGTH_LONG).show();
            return;
        }
        String[] labels = new String[pdfs.size()];
        for (int i = 0; i < pdfs.size(); i++) {
            labels[i] = pdfs.get(i).getParentFile().getName() + "/" + pdfs.get(i).getName();
        }
        new AlertDialog.Builder(this)
            .setTitle("Select a PDF")
            .setItems(labels, (dialog, which) -> openLocalFile(pdfs.get(which)))
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void openLocalFile(File file) {
        try {
            annotatorView.openPdf(file);
            Toast.makeText(this, "Opened: " + file.getName(), Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Error opening PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void loadFromUri(Uri uri) {
        try {
            if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                openLocalFile(new File(uri.getPath()));
                return;
            }
            File temp = new File(getCacheDir(), "active_doc.pdf");
            InputStream in = getContentResolver().openInputStream(uri);
            FileOutputStream out = new FileOutputStream(temp);
            byte[] buf = new byte[4096];
            int len;
            while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
            in.close();
            out.close();
            openLocalFile(temp);
        } catch (Exception e) {
            Toast.makeText(this, "Failed to open PDF URI: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void exportPdf() {
        new AlertDialog.Builder(this)
            .setTitle("Export Annotated PDF (Visible Layers)")
            .setItems(new String[]{
                "Save PDF to Downloads",
                "Email PDF Attachment"
            }, (dialog, which) -> {
                if (which == 0) {
                    savePdfToDownloads();
                } else {
                    emailExportedPdf();
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void savePdfToDownloads() {
        try {
            File outDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (!outDir.exists()) outDir.mkdirs();
            String base = annotatorView.getActivePdfBaseName();
            File outFile = new File(outDir, base + "_Annotated_" + System.currentTimeMillis() + ".pdf");
            annotatorView.exportAnnotatedPdf(outFile);
            Toast.makeText(this, "Saved to Download/" + outFile.getName(), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void emailExportedPdf() {
        try {
            File shareDir = new File(getCacheDir(), "shared_pdfs");
            if (!shareDir.exists()) shareDir.mkdirs();
            String base = annotatorView.getActivePdfBaseName();
            File outFile = new File(shareDir, base + "_Annotated.pdf");
            annotatorView.exportAnnotatedPdf(outFile);

            Uri contentUri = PdfExportProvider.getUriForFile(outFile);

            Intent emailIntent = new Intent(Intent.ACTION_SEND);
            emailIntent.setType("application/pdf");
            emailIntent.putExtra(Intent.EXTRA_SUBJECT, base + " (Annotated)");
            emailIntent.putExtra(Intent.EXTRA_TEXT, "Attached is the annotated PDF exported from MobiScribe Origin.");
            emailIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
            emailIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            startActivity(Intent.createChooser(emailIntent, "Email Annotated PDF"));
        } catch (Exception e) {
            Toast.makeText(this, "Email export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onPause() {
        annotatorView.saveSidecarAnnotations();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        NtxEinkBridge.grantNtxEinkPermission(this, true);
    }

    @Override
    protected void onDestroy() {
        annotatorView.closePdf();
        super.onDestroy();
    }
}