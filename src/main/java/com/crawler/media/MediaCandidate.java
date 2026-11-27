package com.crawler.media;

import java.net.URI;

/** An image reference discovered in a crawled HTML document. */
public record MediaCandidate(URI pageUrl, URI imageUrl, String altText) {
    public MediaCandidate {
        if (pageUrl == null || imageUrl == null) throw new IllegalArgumentException("Page and image URLs are required.");
        altText = altText == null ? "" : altText;
    }
}
