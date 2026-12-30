package app.xingshu.installer;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.util.Locale;

/** Only the verified updater APK is shared with the system package installer. */
public final class UpdateApkProvider extends ContentProvider {
    private static final String MIME_APK = "application/vnd.android.package-archive";

    @Override
    public boolean onCreate() {
        return true;
    }

    static boolean isAllowedReadMode(String mode) {
        if (mode == null) return false;
        String m = mode.trim().toLowerCase(Locale.ROOT);
        return m.startsWith("r") && !m.contains("w") && !m.contains("a");
    }

    private File apk(Uri uri) throws FileNotFoundException {
        if (uri == null || getContext() == null) throw new FileNotFoundException();
        if (!BuildConfig.APPLICATION_ID.concat(".update").equals(uri.getAuthority())) {
            throw new FileNotFoundException();
        }
        String path = uri.getPath();
        if (!"/update.apk".equals(path) && !"/XingShu-Installer.apk".equals(path)) {
            throw new FileNotFoundException();
        }
        File f = new File(getContext().getCacheDir(), "update.apk");
        if (!f.isFile() || f.length() <= 0L) throw new FileNotFoundException("update.apk missing");
        return f;
    }

    @Override
    public String getType(Uri uri) {
        return MIME_APK;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!isAllowedReadMode(mode)) throw new FileNotFoundException("read-only");
        return ParcelFileDescriptor.open(apk(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public AssetFileDescriptor openAssetFile(Uri uri, String mode) throws FileNotFoundException {
        File f = apk(uri);
        ParcelFileDescriptor pfd = openFile(uri, mode);
        return new AssetFileDescriptor(pfd, 0L, f.length());
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String selection, String[] args, String order) {
        try {
            File f = apk(uri);
            if (columns == null || columns.length == 0) {
                columns = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
            }
            MatrixCursor c = new MatrixCursor(columns, 1);
            Object[] row = new Object[columns.length];
            for (int i = 0; i < columns.length; i++) {
                String col = columns[i];
                if (OpenableColumns.DISPLAY_NAME.equals(col)) {
                    row[i] = "XingShu-Installer.apk";
                } else if (OpenableColumns.SIZE.equals(col)) {
                    row[i] = f.length();
                } else if ("mime_type".equals(col)) {
                    row[i] = MIME_APK;
                } else {
                    row[i] = null;
                }
            }
            c.addRow(row);
            return c;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override
    public Uri insert(Uri u, ContentValues v) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri u, ContentValues v, String s, String[] a) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri u, String s, String[] a) {
        throw new UnsupportedOperationException();
    }
}
