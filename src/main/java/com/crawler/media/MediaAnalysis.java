package com.crawler.media;

import java.net.URI;

/** Persistable result of optional visual analysis. */
public record MediaAnalysis(URI pageUrl, URI imageUrl, String localImagePath, String fingerprint,
                            String contentType, String altText, String category, String description,
                            String extractedText, String entitiesJson, String status, String error) { }
