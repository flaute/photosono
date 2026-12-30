package com.flaute.photosono.media;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Checks that a JPEG is complete by walking its segments up to the end-of-image marker.
 * <p>
 * Unlike "does the file end with FF D9", this accepts data appended after the image (Samsung
 * and Google motion photos put a whole video there) and rejects files that were cut off
 * while being copied, which header-only checks miss.
 */
public final class JpegIntegrity {

    private static final int SOI = 0xD8;
    private static final int EOI = 0xD9;
    private static final int SOS = 0xDA;
    private static final int TEM = 0x01;

    private JpegIntegrity() {
    }

    public static boolean isComplete(Path file) throws IOException {
        try (Reader in = new Reader(Files.newInputStream(file))) {
            if (in.read() != 0xFF || in.read() != SOI) {
                return false;
            }
            int marker = nextMarker(in);
            while (marker >= 0) {
                if (marker == EOI) {
                    return true;
                }
                if (marker != TEM) {
                    int length = (in.read() << 8) | in.read();
                    if (length < 2 || !in.skip(length - 2)) {
                        return false;
                    }
                }
                // After SOS comes entropy-coded image data; nextMarker scans through it.
                marker = nextMarker(in);
            }
            return false;
        }
    }

    /**
     * Returns the next marker code, skipping image data, stuffed bytes (FF 00), fill bytes
     * (FF FF) and restart markers (FF D0–D7); -1 at the end of the file.
     */
    private static int nextMarker(Reader in) throws IOException {
        while (true) {
            int b = in.read();
            if (b < 0) {
                return -1;
            }
            if (b != 0xFF) {
                continue;
            }
            int code;
            do {
                code = in.read();
            } while (code == 0xFF);
            if (code < 0) {
                return -1;
            }
            if (code == 0x00 || (code >= 0xD0 && code <= 0xD7)) {
                continue;
            }
            return code;
        }
    }

    /**
     * Buffered, unsynchronized byte reader: image data is scanned one byte at a time.
     */
    private static final class Reader implements AutoCloseable {
        private final InputStream in;
        private final byte[] buffer = new byte[64 * 1024];
        private int position;
        private int limit;

        Reader(InputStream in) {
            this.in = in;
        }

        int read() throws IOException {
            if (position == limit) {
                limit = in.read(buffer);
                position = 0;
                if (limit <= 0) {
                    limit = 0;
                    return -1;
                }
            }
            return buffer[position++] & 0xFF;
        }

        /**
         * Skips n bytes; false if the file ends first.
         */
        boolean skip(long n) throws IOException {
            long buffered = Math.min(n, limit - position);
            position += (int) buffered;
            long remaining = n - buffered;
            while (remaining > 0) {
                if (read() < 0) {
                    return false;
                }
                remaining--;
                long chunk = Math.min(remaining, limit - position);
                position += (int) chunk;
                remaining -= chunk;
            }
            return true;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
