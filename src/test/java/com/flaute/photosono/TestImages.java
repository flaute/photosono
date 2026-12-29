package com.flaute.photosono;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Writes small real image files for tests. */
public final class TestImages {

    private TestImages() {
    }

    /**
     * Writes an image of the given size.
     *
     * @param format an ImageIO format name: jpg, png, gif, bmp or tiff
     * @param seed   varies the picture so different seeds give different hashes
     */
    public static Path write(Path file, String format, int width, int height, int seed) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(seed * 40 % 256, seed * 90 % 256, seed * 150 % 256));
        g.fillRect(0, 0, width, height);
        g.setColor(Color.WHITE);
        g.drawLine(0, 0, width - 1, (seed * 7) % height);
        g.dispose();
        Files.createDirectories(file.toAbsolutePath().getParent());
        if (!ImageIO.write(image, format, file.toFile())) {
            throw new IllegalArgumentException("No ImageIO writer for " + format);
        }
        return file;
    }

    public static Path jpeg(Path file, int width, int height) throws IOException {
        return write(file, "jpg", width, height, 1);
    }

    /** Keeps only the first {@code keep} bytes of the file, like an interrupted copy. */
    public static Path truncate(Path file, int keep) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        Files.write(file, Arrays.copyOf(bytes, keep));
        return file;
    }
}
