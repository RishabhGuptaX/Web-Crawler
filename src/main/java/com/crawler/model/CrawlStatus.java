package com.crawler.model;

/** Outcome category for a page fetch and parse attempt. */
public enum CrawlStatus {
    SUCCESS,
    HTTP_ERROR,
    FETCH_ERROR,
    ROBOTS_BLOCKED,
    UNSUPPORTED_CONTENT,
    SECURITY_BLOCKED
}
