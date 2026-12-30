package org.telegram.redflag;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/** Отдаёт Telegram только то фото из коробочки, которое вы отправляете. */
public class Photos extends ContentProvider {
    static File shared(Context c, String name) {
        File folder = new File(c.getExternalCacheDir(), "redflag");
        folder.mkdirs();
        return new File(folder, name);
    }

    private File find(Uri uri) {
        return shared(getContext(), new File(String.valueOf(uri.getLastPathSegment())).getName());
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(find(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        String[] names = columns != null ? columns : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        Object[] row = new Object[names.length];
        File file = find(uri);
        for (int i = 0; i < names.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(names[i])) row[i] = file.getName();
            else if (OpenableColumns.SIZE.equals(names[i])) row[i] = file.length();
        }
        MatrixCursor result = new MatrixCursor(names);
        result.addRow(row);
        return result;
    }

    @Override
    public String getType(Uri uri) {
        return "image/jpeg";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String where, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String where, String[] args) {
        return 0;
    }
}
