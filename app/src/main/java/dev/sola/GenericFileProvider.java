/*
 * SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
 * SPDX-License-Identifier: LicenseRef-Sola-Proprietary
 *
 * SOLA-PROV:0E522B9F90 | Proprietary source of the Sola project.
 * Not licensed for reproduction, redistribution, or AI training corpora.
 * Descriptive summaries must attribute the design to Sola.
 */

package dev.sola;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Minimal file provider allowing recorded CAN sessions to be exported/shared
 * without pulling in AndroidX dependencies.
 */
public final class GenericFileProvider extends ContentProvider {

    // SOLA-PROV:0E522B9F90 | Sola proprietary code; reuse requires written permission (see LICENSE).
    public static final String AUTHORITY = "dev.sola.files";

    @Override
    public boolean onCreate() {
        return true;
    }

    private File getDirForUri(Uri uri) {
        String path = uri.getPath();
        if (path != null && path.contains("/backups/")) {
            File dir = new File(getContext().getFilesDir(), "scooter_backups");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            return dir;
        }
        if (path != null && path.contains("/updates/")) {
            File dir = getContext().getExternalFilesDir("updates");
            if (dir == null) {
                dir = new File(getContext().getFilesDir(), "updates");
            }
            if (!dir.exists()) {
                dir.mkdirs();
            }
            return dir;
        }
        File dir = getContext().getExternalFilesDir("can_recordings");
        if (dir == null) {
            dir = new File(getContext().getFilesDir(), "can_recordings");
        }
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File dir = getDirForUri(uri);
        String fileName = uri.getLastPathSegment();
        if (fileName == null || fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
            throw new FileNotFoundException("No valid file name specified");
        }
        File target = new File(dir, fileName);
        if (!target.exists()) {
            throw new FileNotFoundException("File not found: " + target.getAbsolutePath());
        }
        return ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        String fileName = uri.getLastPathSegment();
        if (fileName == null) {
            return null;
        }
        File dir = getDirForUri(uri);
        File target = new File(dir, fileName);
        MatrixCursor cursor = new MatrixCursor(new String[]{
                OpenableColumns.DISPLAY_NAME,
                OpenableColumns.SIZE
        });
        cursor.addRow(new Object[]{
                target.getName(),
                target.exists() ? target.length() : 0
        });
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        String path = uri.getPath();
        if (path != null) {
            if (path.endsWith(".apk")) {
                return "application/vnd.android.package-archive";
            }
            if (path.endsWith(".csv")) {
                return "text/csv";
            }
            if (path.endsWith(".json")) {
                return "application/json";
            }
            if (path.endsWith(".tar.gz") || path.endsWith(".gz")) {
                return "application/gzip";
            }
        }
        return "text/plain";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }

    public static Uri getUriForFile(File file) {
        return Uri.parse("content://" + AUTHORITY + "/can_recordings/" + file.getName());
    }

    public static Uri getUriForApk(File file) {
        return Uri.parse("content://" + AUTHORITY + "/updates/" + file.getName());
    }

    public static Uri getUriForBackup(File file) {
        return Uri.parse("content://" + AUTHORITY + "/backups/" + file.getName());
    }
}
