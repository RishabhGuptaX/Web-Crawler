package com.crawler.treasure;

import com.crawler.model.PageResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Case-insensitive phrase search over retained page text. */
public final class TreasureHunt {
    private TreasureHunt() { }

    public static List<Match> search(List<PageResult> pages, String query) {
        if (query == null || query.isBlank()) return List.of();
        Pattern pattern = Pattern.compile(Pattern.quote(query), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        List<Match> matches = new ArrayList<>();
        for (PageResult page : pages) {
            String text = page.text();
            Matcher matcher = pattern.matcher(text);
            if (matcher.find()) {
                int start = Math.max(0, matcher.start() - 90);
                int end = Math.min(text.length(), matcher.end() + 120);
                String snippet = text.substring(start, end);
                matches.add(new Match(page.url().toString(), page.title(), snippet, page.depth()));
            }
        }
        return List.copyOf(matches);
    }

    public record Match(String url, String title, String snippet, int depth) { }
}
