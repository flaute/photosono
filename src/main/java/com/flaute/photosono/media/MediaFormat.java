package com.flaute.photosono.media;

import com.drew.imaging.FileType;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The supported photo and video formats. Each format is stored with one normalized
 * extension, whatever the original file was called (.JPG, .jpeg, .JPEG all become .jpg).
 */
public enum MediaFormat {

    // Photos
    JPEG(FileType.Jpeg, "jpg", "jpeg", "jpe"),
    PNG(FileType.Png, "png"),
    GIF(FileType.Gif, "gif"),
    BMP(FileType.Bmp, "bmp"),
    WEBP(FileType.WebP, "webp"),
    HEIF(FileType.Heif, "heic", "heif", "hif"),
    AVIF(FileType.Avif, "avif"),
    TIFF(FileType.Tiff, "tif", "tiff"),

    // Camera RAW (the size check is skipped: their metadata often describes a preview)
    DNG(FileType.Dng, "dng"),
    CR2(FileType.Cr2, "cr2"),
    CR3(FileType.Crx, "cr3"),
    CRW(FileType.Crw, "crw"),
    NEF(FileType.Nef, "nef", "nrw"),
    ARW(FileType.Arw, "arw"),
    ORF(FileType.Orf, "orf"),
    RAF(FileType.Raf, "raf"),
    RW2(FileType.Rw2, "rw2"),
    PEF(FileType.Pef, "pef"),
    SRW(FileType.Srw, "srw"),

    // Videos
    MP4(FileType.Mp4, "mp4", "m4v", "3gp", "3g2"),
    MOV(FileType.QuickTime, "mov", "qt"),
    AVI(FileType.Avi, "avi");

    private final FileType fileType;
    private final String extension;
    private final Set<String> knownExtensions;

    MediaFormat(FileType fileType, String extension, String... otherExtensions) {
        this.fileType = fileType;
        this.extension = extension;
        this.knownExtensions = Stream.concat(Stream.of(extension), Stream.of(otherExtensions))
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * The format for a detected file type, if it is supported.
     */
    public static Optional<MediaFormat> of(FileType fileType) {
        return Arrays.stream(values()).filter(f -> f.fileType == fileType).findFirst();
    }

    /**
     * The format a file extension claims, if it is one of ours (case is ignored).
     */
    public static Optional<MediaFormat> byExtension(String extension) {
        String lower = extension.toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(f -> f.knownExtensions.contains(lower)).findFirst();
    }

    /**
     * The normalized extension files of this format are stored with.
     */
    public String extension() {
        return extension;
    }
}
