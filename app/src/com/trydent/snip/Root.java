package com.trydent.snip;

import android.graphics.Bitmap;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** One long-lived {@code su} shell for the process: screen captures and settings writes. */
final class Root {
    private static Process proc;
    private static DataInputStream out;
    private static OutputStream in;

    private Root() {}

    private static void open() throws IOException {
        if (proc != null && proc.isAlive()) return;
        proc = new ProcessBuilder("su").redirectErrorStream(false).start();
        out = new DataInputStream(new java.io.BufferedInputStream(proc.getInputStream(), 1 << 20));
        in = proc.getOutputStream();
    }

    /** Starts the shell early so the first capture doesn't pay for su's startup. */
    static void warm() {
        new Thread(() -> {
            synchronized (Root.class) {
                try { open(); } catch (IOException ignored) {}
            }
        }, "snip-su").start();
    }

    private static void reset() {
        if (proc != null) proc.destroy();
        proc = null;
    }

    /**
     * Captures a physical display (SurfaceFlinger id) with screencap's raw output: a 16-byte header (width, height,
     * pixel format, dataspace; little-endian ints) followed by RGBA_8888 rows.
     */
    static synchronized Bitmap capture(String physicalId) throws IOException {
        open();
        try {
            String cmd = "screencap" + (physicalId != null ? " -d " + physicalId : "") + " 2>/dev/null || printf FAILFAILFAILFAIL\n";
            in.write(cmd.getBytes(StandardCharsets.US_ASCII));
            in.flush();
            byte[] head = new byte[16];
            out.readFully(head);
            if (new String(head, 0, 4, StandardCharsets.US_ASCII).equals("FAIL")) {
                throw new IOException("screencap failed");
            }
            ByteBuffer h = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
            int w = h.getInt(), ht = h.getInt(), fmt = h.getInt();
            if (w <= 0 || ht <= 0 || w > 10000 || ht > 10000 || fmt != 1) {
                reset();
                throw new IOException("unexpected screencap header " + w + "x" + ht + " format " + fmt);
            }
            byte[] px = new byte[w * ht * 4];
            out.readFully(px);
            Bitmap b = Bitmap.createBitmap(w, ht, Bitmap.Config.ARGB_8888);
            b.copyPixelsFromBuffer(ByteBuffer.wrap(px));
            return b;
        } catch (IOException e) {
            reset();
            throw e;
        }
    }

    /** Runs a command and waits for it (output discarded). */
    static synchronized void run(String cmd) throws IOException {
        open();
        try {
            String marker = "__snip_done__";
            in.write((cmd + " >/dev/null 2>&1; echo " + marker + "\n").getBytes(StandardCharsets.US_ASCII));
            in.flush();
            StringBuilder line = new StringBuilder();
            while (true) {
                int c = out.read();
                if (c < 0) throw new IOException("su closed");
                if (c == '\n') {
                    if (line.toString().equals(marker)) return;
                    line.setLength(0);
                } else {
                    line.append((char) c);
                }
            }
        } catch (IOException e) {
            reset();
            throw e;
        }
    }
}
