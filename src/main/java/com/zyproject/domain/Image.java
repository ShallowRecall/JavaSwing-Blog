package com.zyproject.domain;

import java.util.Arrays;

/**
 * A picture an article shows. The bytes are the ones that were uploaded, as they are: nothing is recompressed, so
 * what the file says beside its pixels, such as a camera's note of where a picture was taken, stays in it. The
 * array is copied on the way in and out, so that nobody can change what was kept.
 */
public record Image(long id, String name, String contentType, byte[] content) {
    public Image {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("image name is required");
        }
        if (contentType == null || contentType.isBlank()) {
            throw new IllegalArgumentException("image contentType is required");
        }
        content = content == null ? new byte[0] : content.clone();
    }

    /** An image on its way to being kept, which has no number yet. */
    public Image(String name, String contentType, byte[] content) {
        this(0, name, contentType, content);
    }

    @Override
    public byte[] content() {
        return content.clone();
    }

    /** How many bytes the picture takes. */
    public int size() {
        return content.length;
    }

    @Override
    public boolean equals(Object other) {
        return other == this || other instanceof Image image && id == image.id && name.equals(image.name)
                && contentType.equals(image.contentType) && Arrays.equals(content, image.content);
    }

    @Override
    public int hashCode() {
        int result = Long.hashCode(id);
        result = 31 * result + name.hashCode();
        result = 31 * result + contentType.hashCode();
        return 31 * result + Arrays.hashCode(content);
    }

    @Override
    public String toString() {
        return "Image[id=%d, name=%s, contentType=%s, size=%d]".formatted(id, name, contentType, content.length);
    }
}
