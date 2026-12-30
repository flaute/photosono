package com.flaute.photosono.media;

import java.util.Optional;

/**
 * What {@link MediaInspector} found out about a file.
 */
public sealed interface Inspection {

    /**
     * Not a supported photo or video. {@code extension} is the original one, lowercased.
     */
    record Unsupported(String extension) implements Inspection {
    }

    /**
     * Claims to be a supported format (by content or by name) but cannot be read completely.
     */
    record Corrupted(MediaFormat format, String reason) implements Inspection {
    }

    /**
     * A readable photo or video; dimensions are empty when they could not be determined.
     */
    record Valid(MediaFormat format, Optional<Dimensions> dimensions) implements Inspection {
    }

    record Dimensions(int width, int height) {
        @Override
        public String toString() {
            return width + "x" + height;
        }
    }
}
