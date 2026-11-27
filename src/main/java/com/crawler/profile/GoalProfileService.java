package com.crawler.profile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Loads built-in and user-defined profiles and generates a static profile catalog. */
public final class GoalProfileService {
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private static final Map<String, GoalProfile> BUILT_INS = builtIns();

    public List<GoalProfile> available(Path userProfileDirectory) throws IOException {
        Map<String, GoalProfile> result = new LinkedHashMap<>(BUILT_INS);
        if (Files.isDirectory(userProfileDirectory)) {
            try (var files = Files.list(userProfileDirectory)) {
                for (Path file : files.filter(p -> p.getFileName().toString().endsWith(".json")).toList()) {
                    GoalProfile profile = read(file);
                    if (result.containsKey(profile.id()) && !BUILT_INS.containsKey(profile.id())) {
                        throw new IOException("Duplicate user profile: " + profile.id());
                    }
                    if (!BUILT_INS.containsKey(profile.id())) result.put(profile.id(), profile);
                }
            }
        }
        return List.copyOf(result.values());
    }

    public List<GoalProfile> resolve(String specification, Path userProfileDirectory) throws IOException {
        List<GoalProfile> available = available(userProfileDirectory);
        Map<String, GoalProfile> lookup = new LinkedHashMap<>();
        for (GoalProfile p : available) lookup.put(p.id(), p);
        String spec = specification == null || specification.isBlank() ? "general" : specification;
        List<GoalProfile> selected = new ArrayList<>();
        for (String token : spec.split(",")) {
            String id = token.trim().toLowerCase();
            GoalProfile profile = lookup.get(id);
            if (profile == null) throw new IllegalArgumentException("Unknown profile '" + id + "'. Use --list-profiles.");
            if (selected.stream().noneMatch(p -> p.id().equals(profile.id()))) selected.add(profile);
        }
        return List.copyOf(selected);
    }

    public void save(GoalProfile profile, Path userProfileDirectory) throws IOException {
        if (BUILT_INS.containsKey(profile.id())) throw new IllegalArgumentException("Built-in profiles cannot be overwritten.");
        Files.createDirectories(userProfileDirectory);
        JSON.writeValue(userProfileDirectory.resolve(profile.id() + ".json").toFile(), profile);
    }

    public GoalProfile read(Path file) throws IOException {
        JsonNode node = JSON.readTree(file.toFile());
        List<String> modules = new ArrayList<>();
        if (node.path("modules").isArray()) node.path("modules").forEach(n -> modules.add(n.asText()));
        return new GoalProfile(node.path("id").asText(file.getFileName().toString().replace(".json", "")),
                node.path("label").asText("Custom profile"), node.path("description").asText(""), modules);
    }

    public Path generateCatalog(Path outputDirectory, List<GoalProfile> profiles) throws IOException {
        Files.createDirectories(outputDirectory);
        StringBuilder cards = new StringBuilder();
        for (GoalProfile p : profiles) {
            cards.append("<article class='card'><span class='tag'>").append(escape(String.join(" · ", p.modules())))
                    .append("</span><h2>").append(escape(p.label())).append("</h2><p>")
                    .append(escape(p.description())).append("</p><code>--profile ").append(escape(p.id()))
                    .append("</code></article>");
        }
        String html = """
                <!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Crawl Profiles</title><style>
                :root{--bg:#fbf8f0;--ink:#352d20;--muted:#82765f;--line:#eadfc9;--gold:#bd8b2f;--golddeep:#8d641e;--panel:#fffdf8;--soft:#f4e8c9}
                *{box-sizing:border-box}body{margin:0;background:radial-gradient(circle at 8% 0,#f3e7c9,transparent 28%),var(--bg);color:var(--ink);font:15px/1.6 Inter,system-ui,sans-serif}main{max-width:1180px;margin:auto;padding:30px 22px}.hero{padding:34px;border-radius:24px;color:#fffaf0;background:linear-gradient(118deg,#514126,#82612d 55%,#bd8b2f)}h1{font-size:36px;margin:0}.hero p{color:#f7edda}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(250px,1fr));gap:16px;margin-top:22px}.card{background:var(--panel);border:1px solid var(--line);border-radius:18px;padding:21px;box-shadow:0 12px 30px #563e190c}.tag{display:inline-block;background:var(--soft);color:var(--golddeep);padding:5px 10px;border-radius:99px;font-size:11px;font-weight:800}h2{margin:12px 0 4px;font-size:20px}.card p{color:var(--muted);min-height:60px}.card code{display:inline-block;background:#f7f0e1;color:#6c4c17;padding:9px 12px;border-radius:9px;font-weight:700}a{color:var(--golddeep)}.hint{color:var(--muted);margin-top:24px}</style></head><body><main>
                <header class="hero"><h1>Choose a crawl goal</h1><p>Reusable workflows built on the same Java crawling engine. Combine profiles with commas.</p></header>
                <div class="grid">__CARDS__</div><p class="hint">Example: <code>mvn exec:java -Dexec.args="--seed https://your-site.example --profile monitor,extract"</code></p>
                <p class="hint">User profiles can be added as JSON files in <code>data/profiles/</code>. Only crawl sites you own or are authorized to inspect.</p></main></body></html>
                """.replace("__CARDS__", cards.toString());
        Path output = outputDirectory.resolve("profiles.html");
        Files.writeString(output, html, StandardCharsets.UTF_8);
        return output;
    }

    public static Map<String, GoalProfile> builtIns() {
        Map<String, GoalProfile> profiles = new LinkedHashMap<>();
        profiles.put("general", new GoalProfile("general", "General crawl", "Explore permitted pages, collect metadata, links, text and crawl metrics.", List.of()));
        profiles.put("monitor", new GoalProfile("monitor", "Website Watchtower", "Compare page snapshots across runs and report new or changed content.", List.of("monitor")));
        profiles.put("extract", new GoalProfile("extract", "Data Extraction Studio", "Extract user-selected fields from archived HTML using CSS selectors.", List.of("extract")));
        profiles.put("audit", new GoalProfile("audit", "Website Health Audit", "Inspect titles, descriptions, headings, image alt text and crawled broken links.", List.of("audit")));
        profiles.put("research", new GoalProfile("research", "Research Workspace", "Collect source-linked page content, keyword matches and visual intelligence metadata.", List.of("research")));
        return Collections.unmodifiableMap(profiles);
    }

    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
