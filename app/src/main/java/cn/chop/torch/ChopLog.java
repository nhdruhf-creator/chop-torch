package cn.chop.torch;

import android.content.Context;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Append-only diagnostic log for chop detection, capped by truncation. */
final class ChopLog {
    private static Context app;
    private static final SimpleDateFormat FMT =
            new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);

    static void init(Context ctx) {
        app = ctx.getApplicationContext();
    }

    static synchronized void log(String msg) {
        if (app == null) return;
        try {
            File f = new File(app.getFilesDir(), "chop.log");
            if (f.length() > 60_000) {
                String all = new String(java.nio.file.Files.readAllBytes(f.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8);
                String[] lines = all.split("\n");
                StringBuilder keep = new StringBuilder();
                for (int i = Math.max(0, lines.length - 200); i < lines.length; i++) {
                    keep.append(lines[i]).append('\n');
                }
                try (FileWriter w = new FileWriter(f)) {
                    w.write(keep.toString());
                }
            }
            try (FileWriter w = new FileWriter(f, true)) {
                w.write(FMT.format(new Date()) + " " + msg + "\n");
            }
        } catch (Exception ignored) {
        }
    }
}
