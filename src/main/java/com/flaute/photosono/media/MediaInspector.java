package com.flaute.photosono.media;

import com.drew.imaging.FileType;
import com.drew.imaging.FileTypeDetector;
import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.Directory;
import com.drew.metadata.Metadata;
import com.drew.metadata.avi.AviDirectory;
import com.drew.metadata.bmp.BmpHeaderDirectory;
import com.drew.metadata.exif.ExifDirectoryBase;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.ExifSubIFDDirectory;
import com.drew.metadata.gif.GifHeaderDirectory;
import com.drew.metadata.heif.HeifDirectory;
import com.drew.metadata.jpeg.JpegDirectory;
import com.drew.metadata.mov.media.QuickTimeVideoDirectory;
import com.drew.metadata.mp4.media.Mp4VideoDirectory;
import com.drew.metadata.png.PngDirectory;
import com.drew.metadata.webp.WebpDirectory;
import com.flaute.photosono.media.Inspection.Dimensions;
import org.springframework.stereotype.Component;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * Finds out what a file really is from its content (not its name), whether it can be read,
 * and its width and height.
 */
@Component
public class MediaInspector {

    static Optional<Dimensions> dimensions(MediaFormat format, Metadata metadata) {
        return switch (format) {
            case JPEG -> read(metadata, JpegDirectory.class, JpegDirectory.TAG_IMAGE_WIDTH, JpegDirectory.TAG_IMAGE_HEIGHT);
            case PNG -> read(metadata, PngDirectory.class, PngDirectory.TAG_IMAGE_WIDTH, PngDirectory.TAG_IMAGE_HEIGHT);
            case GIF -> read(metadata, GifHeaderDirectory.class, GifHeaderDirectory.TAG_IMAGE_WIDTH, GifHeaderDirectory.TAG_IMAGE_HEIGHT);
            case BMP -> read(metadata, BmpHeaderDirectory.class, BmpHeaderDirectory.TAG_IMAGE_WIDTH, BmpHeaderDirectory.TAG_IMAGE_HEIGHT);
            case WEBP -> read(metadata, WebpDirectory.class, WebpDirectory.TAG_IMAGE_WIDTH, WebpDirectory.TAG_IMAGE_HEIGHT);
            case TIFF -> read(metadata, ExifIFD0Directory.class, ExifDirectoryBase.TAG_IMAGE_WIDTH, ExifDirectoryBase.TAG_IMAGE_HEIGHT);
            // HEIF images are stored in tiles: the HEIF box often gives the tile size (e.g. 512x512),
            // the EXIF block gives the real picture size, so EXIF wins.
            case HEIF, AVIF ->
                    read(metadata, ExifSubIFDDirectory.class, ExifDirectoryBase.TAG_EXIF_IMAGE_WIDTH, ExifDirectoryBase.TAG_EXIF_IMAGE_HEIGHT)
                            .or(() -> read(metadata, HeifDirectory.class, HeifDirectory.TAG_IMAGE_WIDTH, HeifDirectory.TAG_IMAGE_HEIGHT));
            case MP4 -> read(metadata, Mp4VideoDirectory.class, Mp4VideoDirectory.TAG_WIDTH, Mp4VideoDirectory.TAG_HEIGHT);
            case MOV -> read(metadata, QuickTimeVideoDirectory.class, QuickTimeVideoDirectory.TAG_WIDTH, QuickTimeVideoDirectory.TAG_HEIGHT);
            case AVI -> read(metadata, AviDirectory.class, AviDirectory.TAG_WIDTH, AviDirectory.TAG_HEIGHT);
            case DNG, CR2, CR3, CRW, NEF, ARW, ORF, RAF, RW2, PEF, SRW -> Optional.empty();
        };
    }

    /**
     * The largest width/height pair found in any directory of the given type.
     */
    private static Optional<Dimensions> read(Metadata metadata, Class<? extends Directory> type,
                                             int widthTag, int heightTag) {
        Dimensions best = null;
        for (Directory directory : metadata.getDirectoriesOfType(type)) {
            Integer width = directory.getInteger(widthTag);
            Integer height = directory.getInteger(heightTag);
            if (width == null || height == null || width == 0 || height == 0) {
                continue;
            }
            // BMP stores top-down images with a negative height
            Dimensions found = new Dimensions(Math.abs(width), Math.abs(height));
            if (best == null || (long) found.width() * found.height() > (long) best.width() * best.height()) {
                best = found;
            }
        }
        return Optional.ofNullable(best);
    }

    static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot <= 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * @throws IOException only if the file itself cannot be read; damaged content is
     *                     reported as {@link Inspection.Corrupted}
     */
    public Inspection inspect(Path file) throws IOException {
        String fileName = file.getFileName().toString();
        String extension = extensionOf(fileName);

        FileType detected;
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            detected = FileTypeDetector.detectFileType(in, fileName);
        }

        Optional<MediaFormat> format = MediaFormat.of(detected);
        if (format.isEmpty()) {
            // Named like a photo/video but the content is not recognisable: damaged, not foreign.
            return MediaFormat.byExtension(extension)
                    .<Inspection>map(claimed -> new Inspection.Corrupted(claimed,
                            "content is not " + claimed.name() + " (detected: " + detected + ")"))
                    .orElseGet(() -> new Inspection.Unsupported(extension));
        }

        MediaFormat mediaFormat = format.get();
        Metadata metadata;
        try {
            metadata = ImageMetadataReader.readMetadata(file.toFile());
        } catch (ImageProcessingException | IOException | RuntimeException e) {
            return new Inspection.Corrupted(mediaFormat, "metadata cannot be read: " + e.getMessage());
        }

        if (mediaFormat == MediaFormat.JPEG && !JpegIntegrity.isComplete(file)) {
            return new Inspection.Corrupted(mediaFormat, "JPEG is cut off (no end-of-image marker)");
        }

        return new Inspection.Valid(mediaFormat, dimensions(mediaFormat, metadata));
    }
}
