package com.safisave.app.service;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;
import androidx.documentfile.provider.DocumentFile;

import com.safisave.app.data.Settings;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * Moves a finished file from the job's private directory to where the user can see it:
 * a SAF folder they picked, or Movies/SafiSave (Music/SafiSave for audio) through MediaStore
 * on Android 10+ so it shows up in the gallery and music apps.
 */
public final class MediaSaver {
    private MediaSaver() {}

    public static final String FOLDER = "SafiSave";

    public static class Saved {
        public Uri uri;
        public String name;
        public String mime;
        public long size;
    }

    public static Saved save(Context context, File src, @Nullable String subFolder, boolean audio) throws IOException {
        Saved out = new Saved();
        out.name = src.getName();
        out.size = src.length();
        out.mime = mimeFor(out.name, audio);
        String sub = subFolder == null ? null : sanitize(subFolder);

        String tree = new Settings(context).treeUri();
        if (tree != null) {
            Uri saved = saveToTree(context, Uri.parse(tree), src, sub, out.mime);
            if (saved != null) {
                out.uri = saved;
                return out;
            }
            // Folder permission lost: fall back to the default location.
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            out.uri = saveToMediaStore(context, src, sub, out.mime, audio);
        } else {
            out.uri = saveLegacy(context, src, sub, out.mime, audio);
        }
        return out;
    }

    @Nullable
    private static Uri saveToTree(Context context, Uri treeUri, File src, @Nullable String sub, String mime) throws IOException {
        DocumentFile dir = DocumentFile.fromTreeUri(context, treeUri);
        if (dir == null || !dir.canWrite()) return null;
        if (sub != null) {
            DocumentFile child = dir.findFile(sub);
            dir = child != null && child.isDirectory() ? child : dir.createDirectory(sub);
            if (dir == null) return null;
        }
        DocumentFile file = dir.createFile(mime, src.getName());
        if (file == null) return null;
        copy(context.getContentResolver(), src, file.getUri());
        return file.getUri();
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private static Uri saveToMediaStore(Context context, File src, @Nullable String sub, String mime, boolean audio) throws IOException {
        ContentResolver cr = context.getContentResolver();
        String base = audio ? Environment.DIRECTORY_MUSIC : Environment.DIRECTORY_MOVIES;
        Uri collection = audio
                ? MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                : MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Uri item;
        try {
            item = insert(cr, collection, src.getName(), mime, base + "/" + FOLDER + (sub != null ? "/" + sub : ""));
        } catch (IllegalArgumentException e) {
            // A MIME type the media collection refuses: keep it in Download/SafiSave instead.
            item = insert(cr, MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), src.getName(), mime,
                    Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER + (sub != null ? "/" + sub : ""));
        }
        if (item == null) throw new IOException("MediaStore insert failed");
        try {
            copy(cr, src, item);
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(item, done, null, null);
            return item;
        } catch (IOException e) {
            cr.delete(item, null, null);
            throw e;
        }
    }

    private static Uri insert(ContentResolver cr, Uri collection, String name, String mime, String relativePath) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        return cr.insert(collection, v);
    }

    @SuppressWarnings("deprecation")
    private static Uri saveLegacy(Context context, File src, @Nullable String sub, String mime, boolean audio) throws IOException {
        File base = Environment.getExternalStoragePublicDirectory(audio ? Environment.DIRECTORY_MUSIC : Environment.DIRECTORY_MOVIES);
        File dir = new File(base, FOLDER + (sub != null ? "/" + sub : ""));
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
        File dest = new File(dir, src.getName());
        int n = 1;
        while (dest.exists()) {
            String name = src.getName();
            int dot = name.lastIndexOf('.');
            dest = new File(dir, (dot > 0 ? name.substring(0, dot) : name) + " (" + n++ + ")" + (dot > 0 ? name.substring(dot) : ""));
        }
        try (InputStream in = new FileInputStream(src); OutputStream os = new java.io.FileOutputStream(dest)) {
            pipe(in, os);
        }
        MediaScannerConnection.scanFile(context, new String[]{dest.getAbsolutePath()}, new String[]{mime}, null);
        return FileProvider.getUriForFile(context, context.getPackageName() + ".files", dest);
    }

    private static void copy(ContentResolver cr, File src, Uri dest) throws IOException {
        try (InputStream in = new FileInputStream(src); OutputStream os = cr.openOutputStream(dest, "w")) {
            if (os == null) throw new IOException("Cannot open " + dest);
            pipe(in, os);
        }
    }

    private static void pipe(InputStream in, OutputStream os) throws IOException {
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
    }

    public static String mimeFor(String name, boolean audio) {
        String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.US);
        switch (ext) {
            case "mkv": return "video/x-matroska";
            case "mka": return "audio/x-matroska";
            case "webm": return audio ? "audio/webm" : "video/webm";
            case "mp4": return audio ? "audio/mp4" : "video/mp4";
            case "m4a": return "audio/mp4";
            case "opus": case "ogg": return "audio/ogg";
            case "mp3": return "audio/mpeg";
            case "flac": return "audio/flac";
            case "wav": return "audio/wav";
            case "aac": return "audio/aac";
            default:
                String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                return m != null ? m : (audio ? "audio/*" : "video/*");
        }
    }

    private static String sanitize(String s) {
        String r = s.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (r.length() > 80) r = r.substring(0, 80).trim();
        return r.isEmpty() ? "Playlist" : r;
    }
}
