package com.utopios.jobs.storage;

public enum AttachmentKind {
    CV("cv"),
    COVER_LETTER("cover-letter");

    private final String slug;

    AttachmentKind(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }
}
