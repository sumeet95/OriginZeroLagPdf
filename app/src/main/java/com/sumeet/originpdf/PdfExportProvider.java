package com.sumeet.originpdf;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

public class PdfExportProvider extends ContentProvider {

    public static final String AUTHORITY = "com.sumeet.originpdf.fileprovider";

    public static Uri getUriForFile(File file) {
        return new Uri.Builder()
            .scheme("content")
            .authority(AUTHORITY)
            .appendPath(file.getName())
            .build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (getContext() == null || uri.getLastPathSegment() == null) {
            throw new FileNotFoundException("Invalid URI");
        }
        File exportDir = new File(getContext().getCacheDir(), "shared_pdfs");
        File target = new File(exportDir, uri.getLastPathSegment());
        if (!target.exists()) {
            throw new FileNotFoundException("File not found: " + target.getAbsolutePath());
        }
        return ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        if (getContext() == null || uri.getLastPathSegment() == null) return null;
        File exportDir = new File(getContext().getCacheDir(), "shared_pdfs");
        File target = new File(exportDir, uri.getLastPathSegment());

        String[] cols = (projection != null) ? projection : new String[]{
            OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE
        };
        MatrixCursor cursor = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) {
                row[i] = target.getName();
            } else if (OpenableColumns.SIZE.equals(cols[i])) {
                row[i] = target.exists() ? target.length() : 0L;
            }
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        return "application/pdf";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) { return null; }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}