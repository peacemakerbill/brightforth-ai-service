package com.brightsist.ai.documents;

/** A person's logo as JPEG bytes with its size in pixels. */
public record Logo(byte[] jpeg, int width, int height) {
}
