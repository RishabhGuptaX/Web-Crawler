package com.crawler.parser;

import com.crawler.util.ContentFingerprint;
import com.crawler.media.MediaCandidate;
import com.crawler.util.UrlNormalizer;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.Charset;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class HtmlParser {
    private static final Pattern CHARSET = Pattern.compile("(?i)charset\\s*=\\s*([^;\\s]+)");

    public ParsedPage parse(byte[] html, String contentType, URI baseUri, int maxTextChars) throws IOException {
        Charset charset = charset(contentType);
        Document document = Jsoup.parse(new ByteArrayInputStream(html), charset == null ? null : charset.name(), baseUri.toString());
        String text = document.text();
        if (text.length() > maxTextChars) text = text.substring(0, maxTextChars);
        URI linkBase = baseUri;
        Element baseElement = document.selectFirst("base[href]");
        if (baseElement != null) {
            try { linkBase = UrlNormalizer.resolve(baseUri, baseElement.attr("href")); }
            catch (IllegalArgumentException ignored) { /* malformed base tag: fall back to final page URL */ }
        }
        Set<URI> links = new LinkedHashSet<>();
        for (Element element : document.select("a[href],area[href]")) {
            try { links.add(UrlNormalizer.resolve(linkBase, element.attr("href"))); }
            catch (IllegalArgumentException ignored) { /* unsupported schemes and malformed links are skipped */ }
        }
        Set<MediaCandidate> images = new LinkedHashSet<>();
        for (Element element : document.select("img[src],img[data-src],img[srcset]")) {
            String source = element.attr("src");
            if (source == null || source.isBlank()) source = element.attr("data-src");
            if ((source == null || source.isBlank()) && element.hasAttr("srcset")) {
                source = element.attr("srcset").split(",", 2)[0].trim().split("\\s+", 2)[0];
            }
            try {
                if (source != null && !source.isBlank()) images.add(new MediaCandidate(baseUri,
                        UrlNormalizer.resolve(linkBase, source), element.attr("alt")));
            } catch (IllegalArgumentException ignored) { /* unsupported or malformed media URL */ }
        }
        return new ParsedPage(document.title(), text, links, images, ContentFingerprint.sha256NormalizedText(text));
    }

    private Charset charset(String contentType) {
        if (contentType != null) {
            Matcher matcher = CHARSET.matcher(contentType);
            if (matcher.find()) {
                String name = matcher.group(1).replace("\"", "").replace("'", "");
                try { return Charset.forName(name); } catch (Exception ignored) { return null; }
            }
        }
        return null; // Jsoup performs BOM/meta charset detection.
    }

    public record ParsedPage(String title, String text, Set<URI> links, Set<MediaCandidate> images, String contentFingerprint) {
        public ParsedPage { links = Set.copyOf(links); images = Set.copyOf(images); }
    }
}
