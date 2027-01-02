package com.moral.keyboard;

import android.content.Context;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.zip.GZIPInputStream;

/**
 * TinyASR (Telegram, Apache-2.0) native bridge + model downloads.
 * Models are downloaded once from Hugging Face and then run fully offline:
 *   en -> en-ru-uk.tzf, bn -> bn.tzf, plus silero_vad.onnx (always needed).
 */
public class TinyAsr {

    static {
        System.loadLibrary("tinyasr_jni");
    }

    public static native long nativeLoad(String asrPath, String vadPath);
    public static native void nativeFree(long model);
    public static native long nativeSessionNew(long model, String lang);
    public static native String nativeSessionPush(long session, float[] pcm);
    public static native String nativeSessionFinish(long session);
    public static native void nativeSessionFree(long session);
    public static native String nativeLastError();

    private static final String BASE =
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/";

    public interface Progress {
        void onProgress(String what, int percent); // percent -1 = unknown
    }

    public static File modelDir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "models");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File asrFile(Context ctx, String lang) {
        return new File(modelDir(ctx), lang.equals("bn") ? "bn.tzf" : "en-ru-uk.tzf");
    }

    public static File vadFile(Context ctx) {
        return new File(modelDir(ctx), "silero_vad.onnx");
    }

    // exact decompressed sizes; a truncated file must re-download, never reach native code
    private static long expectedSize(String lang) {
        return lang.equals("bn") ? 40115488L : 38257705L;
    }
    private static final long VAD_SIZE = 2204103L;

    public static boolean modelsReady(Context ctx, String lang) {
        return asrFile(ctx, lang).length() == expectedSize(lang)
                && vadFile(ctx).length() == VAD_SIZE;
    }

    /** Download (once) the pack for lang + VAD. Blocking; call off the UI thread. */
    public static void ensureModels(Context ctx, String lang, Progress progress) throws Exception {
        if (vadFile(ctx).length() != VAD_SIZE) {
            downloadGz(BASE + "silero_vad.onnx.gz", vadFile(ctx), "voice detector", progress);
        }
        File asr = asrFile(ctx, lang);
        if (asr.length() != expectedSize(lang)) {
            String pack = lang.equals("bn") ? "bn.tzf.gz" : "en-ru-uk.tzf.gz";
            String label = lang.equals("bn") ? "Bangla voice model (~36 MB)" : "English voice model (~33 MB)";
            downloadGz(BASE + pack, asr, label, progress);
        }
    }

    private static void downloadGz(String url, File dest, String label, Progress progress) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(30000);
        conn.setReadTimeout(60000);
        conn.connect();
        if (conn.getResponseCode() != 200) {
            throw new Exception("Download failed (HTTP " + conn.getResponseCode() + ") for " + label);
        }
        long total = conn.getContentLengthLong();
        File tmp = new File(dest.getParent(), dest.getName() + ".tmp");
        try (InputStream raw = new BufferedInputStream(conn.getInputStream());
             CountingInputStream counting = new CountingInputStream(raw);
             GZIPInputStream gz = new GZIPInputStream(counting);
             OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[65536];
            int n;
            int lastPct = -1;
            while ((n = gz.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (progress != null && total > 0) {
                    int pct = (int) (counting.count * 100 / total);
                    if (pct != lastPct) { lastPct = pct; progress.onProgress(label, pct); }
                }
            }
        } finally {
            conn.disconnect();
        }
        if (dest.exists()) dest.delete();
        if (!tmp.renameTo(dest)) throw new Exception("Could not save " + label);
        if (progress != null) progress.onProgress(label, 100);
    }

    private static class CountingInputStream extends InputStream {
        private final InputStream in;
        long count = 0;
        CountingInputStream(InputStream in) { this.in = in; }
        public int read() throws java.io.IOException {
            int b = in.read(); if (b >= 0) count++; return b;
        }
        public int read(byte[] b, int off, int len) throws java.io.IOException {
            int n = in.read(b, off, len); if (n > 0) count += n; return n;
        }
        public void close() throws java.io.IOException { in.close(); }
    }
}
