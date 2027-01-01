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
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Finds out what a file really is from its content (not its name), whether it can be read,
 * and its width and height.
 */
@Component
public class MediaInspector {

    private static final Pattern MP4_BRAND = Pattern.compile("mp4.|iso.|avc1|3g..|M4V.");
    private static final int MAX_FTYP_BYTES = 256;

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
            // MP4s recognised by isMp4() were read by the library as QuickTime.
            case MP4 -> read(metadata, Mp4VideoDirectory.class, Mp4VideoDirectory.TAG_WIDTH, Mp4VideoDirectory.TAG_HEIGHT)
                    .or(() -> dimensions(MediaFormat.MOV, metadata));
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

    /**
     * Whether the brands at the start of the file (its {@code ftyp} box) say MP4 or 3GP. The library
     * reports every main brand it does not know (e.g. mp4v, FACE, 3gp7) as QuickTime.
     */
    private static boolean isMp4(Path file) throws IOException {
        byte[] start;
        try (InputStream in = Files.newInputStream(file)) {
            start = in.readNBytes(MAX_FTYP_BYTES);
        }
        String text = new String(start, StandardCharsets.ISO_8859_1);
        if (start.length < 16 || !text.startsWith("ftyp", 4) || text.startsWith("qt  ", 8)) {
            return false;
        }
        int end = Math.min(ByteBuffer.wrap(start).getInt(), start.length);
        // 4 bytes each: the main brand, a version number, then the compatible brands
        for (int i = 8; i + 4 <= end; i += 4) {
            if (i != 12 && MP4_BRAND.matcher(text.substring(i, i + 4)).matches()) {
                return true;
            }
        }
        return false;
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

        if (detected == FileType.QuickTime && isMp4(file)) {
            detected = FileType.Mp4;
        }

        Optional<MediaFormat> format = MediaFormat.of(detected);
        if (format.isEmpty()) {
            FileType unsupported = detected;
            // Named like a photo/video but the content is not recognisable: damaged, not foreign.
            return MediaFormat.byExtension(extension)
                    .<Inspection>map(claimed -> new Inspection.Corrupted(claimed,
                            "content is not " + claimed.name() + " (detected: " + unsupported + ")"))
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
