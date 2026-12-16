package com.wingman.sammy.dto;

public record SavedMedia(
    Long id,
    String path,
    String filename,
    String mimeType
) {}
