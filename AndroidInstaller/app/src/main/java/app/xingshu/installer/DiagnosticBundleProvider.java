package app.xingshu.installer;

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

/** Only the diagnostic bundle exported last is shared, read-only, with the app picked by the player. */
public final class DiagnosticBundleProvider extends ContentProvider {
    private static final String AUTHORITY = BuildConfig.APPLICATION_ID + ".diagnostics";
    private static final String PATH = "/bundle.zip";

    static File folder(Context context) {
        return new File(context.getCacheDir(), "diagnostics");
    }

    static Uri uri() {
        return new Uri.Builder().scheme("content").authority(AUTHORITY).path(PATH).build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    private File bundle(Uri uri) throws FileNotFoundException {
        if (!AUTHORITY.equals(uri.getAuthority()) || !PATH.equals(uri.getPath())) throw new FileNotFoundException();
        File[] files = folder(getContext()).listFiles();
        if (files == null || files.length != 1 || !files[0].isFile()) throw new FileNotFoundException();
        return files[0];
    }

    @Override
    public String getType(Uri uri) {
        return DiagnosticBundle.MIME;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(bundle(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String selection, String[] args, String order) {
        try {
            File file = bundle(uri);
            String[] names = columns == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : columns;
            Object[] row = new Object[names.length];
            for (int i = 0; i < names.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(names[i])) row[i] = file.getName();
                else if (OpenableColumns.SIZE.equals(names[i])) row[i] = file.length();
            }
            MatrixCursor cursor = new MatrixCursor(names, 1);
            cursor.addRow(row);
            return cursor;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
}
