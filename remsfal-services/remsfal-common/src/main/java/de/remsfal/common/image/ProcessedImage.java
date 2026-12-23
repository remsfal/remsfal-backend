package de.remsfal.common.image;

import jakarta.ws.rs.core.MediaType;

import java.util.Arrays;

/**
 * A re-encoded, square image variant produced by {@link ImageProcessor}.
 *
 * @param size the requested edge length in pixels
 * @param content the encoded image without input metadata
 * @param format the encoding of the image
 *
 * @author Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
public record ProcessedImage(int size, byte[] content, Format format) {

    public enum Format {
        JPEG("jpeg", "jpg"),
        WEBP("webp", "webp");

        private final MediaType mediaType;
        private final String fileExtension;

        Format(final String subtype, final String fileExtension) {
            this.mediaType = new MediaType("image", subtype);
            this.fileExtension = fileExtension;
        }

        public MediaType mediaType() {
            return mediaType;
        }
    }

    public static final MediaType MEDIA_TYPE = Format.JPEG.mediaType;
    public static final String FILE_EXTENSION = Format.JPEG.fileExtension;

    public ProcessedImage(final int size, final byte[] content) {
        this(size, content, Format.JPEG);
    }

    public MediaType contentType() {
        return format.mediaType;
    }

    public String fileExtension() {
        return format.fileExtension;
    }

    @Override
    public boolean equals(final Object o) {
        return o instanceof ProcessedImage other
            && size == other.size
            && format == other.format
            && Arrays.equals(content, other.content);
    }

    @Override
    public int hashCode() {
        return 31 * (31 * Integer.hashCode(size) + format.hashCode()) + Arrays.hashCode(content);
    }

    @Override
    public String toString() {
        return "ProcessedImage[size=" + size + ", format=" + format + ", content=" + content.length + " bytes]";
    }

}
