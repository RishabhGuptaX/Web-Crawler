package com.crawler.extract;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.crawler.model.PageResult;
import com.crawler.util.HtmlSnapshotStore;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Executes safe, bounded CSS selector recipes against locally archived HTML; no extra HTTP fetches. */
public final class DataExtractionService {
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    public ExtractionRecipe loadRecipe(Path recipeFile) throws Exception {
        JsonNode root = JSON.readTree(recipeFile.toFile());
        List<ExtractionField> fields = new ArrayList<>();
        for (JsonNode node : root.path("fields")) {
            fields.add(new ExtractionField(node.path("name").asText(), node.path("selector").asText(),
                    node.path("attribute").asText("text"), node.path("multiple").asBoolean(false),
                    node.path("required").asBoolean(false), node.path("regex").asText("")));
        }
        return new ExtractionRecipe(root.path("name").asText(recipeFile.getFileName().toString()),
                root.path("description").asText(""), fields);
    }

    public ExtractionRecipe defaultRecipe() {
        return new ExtractionRecipe("General page fields", "Basic title and metadata for each archived HTML page.", List.of(
                new ExtractionField("h1", "h1", "text", false, false, ""),
                new ExtractionField("meta_description", "meta[name=description]", "content", false, false, ""),
                new ExtractionField("canonical_url", "link[rel=canonical]", "href", false, false, ""),
                new ExtractionField("first_heading", "h2", "text", false, false, "")));
    }

    public ExtractionResult extract(Path outputDirectory, List<PageResult> pages, ExtractionRecipe recipe) throws Exception {
        List<ExtractionRecord> records = new ArrayList<>();
        int missingSnapshots = 0;
        for (PageResult page : pages) {
            if (!page.successful()) continue;
            Path snapshot = HtmlSnapshotStore.pathFor(outputDirectory, page.url());
            if (!Files.isRegularFile(snapshot)) { missingSnapshots++; continue; }
            Document document = Jsoup.parse(snapshot.toFile(), null, page.url().toString());
            Map<String, String> values = new LinkedHashMap<>();
            List<String> missingRequired = new ArrayList<>();
            for (ExtractionField field : recipe.fields()) {
                String value;
                try {
                    Elements selected = document.select(field.selector());
                    List<String> extracted = new ArrayList<>();
                    int limit = field.multiple() ? Math.min(25, selected.size()) : Math.min(1, selected.size());
                    for (int i = 0; i < limit; i++) {
                        Element element = selected.get(i);
                        String item = "text".equalsIgnoreCase(field.attribute()) ? element.text()
                                : "html".equalsIgnoreCase(field.attribute()) ? element.html()
                                : element.attr(field.attribute());
                        item = normalize(item);
                        if (!item.isBlank()) extracted.add(applyRegex(item, field.regex()));
                    }
                    value = String.join(" | ", extracted);
                } catch (Exception selectorError) {
                    value = "";
                }
                if (value.length() > 4_000) value = value.substring(0, 4_000);
                values.put(field.name(), value);
                if (field.required() && value.isBlank()) missingRequired.add(field.name());
            }
            records.add(new ExtractionRecord(page.url().toString(), page.title(), values, missingRequired));
        }
        Files.createDirectories(outputDirectory);
        JSON.writeValue(outputDirectory.resolve("extracted-data.json").toFile(), records);
        writeCsv(outputDirectory.resolve("extracted-data.csv"), recipe, records);
        writeStudio(outputDirectory.resolve("extraction-studio.html"), recipe, records, missingSnapshots);
        return new ExtractionResult(recipe.name(), records.size(), missingSnapshots,
                outputDirectory.resolve("extracted-data.csv"), outputDirectory.resolve("extraction-studio.html"));
    }

    public void writeStudioInfo(Path outputDirectory, ExtractionRecipe recipe) throws Exception {
        Files.createDirectories(outputDirectory);
        writeStudio(outputDirectory.resolve("extraction-studio.html"), recipe, List.of(), 0);
        JSON.writeValue(outputDirectory.resolve("extracted-data.json").toFile(), List.of());
        writeCsv(outputDirectory.resolve("extracted-data.csv"), recipe, List.of());
    }

    private void writeCsv(Path file, ExtractionRecipe recipe, List<ExtractionRecord> records) throws Exception {
        StringBuilder csv = new StringBuilder("url,title");
        for (ExtractionField field : recipe.fields()) csv.append(',').append(csv(field.name()));
        csv.append(",missing_required_fields\n");
        for (ExtractionRecord row : records) {
            csv.append(csv(row.url())).append(',').append(csv(row.title()));
            for (ExtractionField field : recipe.fields()) csv.append(',').append(csv(row.values().getOrDefault(field.name(), "")));
            csv.append(',').append(csv(String.join(";", row.missingRequired()))).append('\n');
        }
        Files.writeString(file, csv.toString(), StandardCharsets.UTF_8);
    }

    private void writeStudio(Path file, ExtractionRecipe recipe, List<ExtractionRecord> records, int missingSnapshots) throws Exception {
        StringBuilder headers = new StringBuilder("<th>Source URL</th><th>Page title</th>");
        for (ExtractionField field : recipe.fields()) headers.append("<th>").append(escape(field.name())).append("</th>");
        StringBuilder rows = new StringBuilder();
        for (ExtractionRecord record : records) {
            rows.append("<tr><td class='url'>").append(escape(record.url())).append("</td><td>").append(escape(record.title())).append("</td>");
            for (ExtractionField field : recipe.fields()) rows.append("<td>").append(escape(record.values().getOrDefault(field.name(), ""))).append("</td>");
            rows.append("</tr>");
        }
        if (records.isEmpty()) rows.append("<tr><td colspan='").append(recipe.fields().size() + 2)
                .append("'>No extracted records yet. Run with --profile extract to populate this preview.</td></tr>");
        String html = """
                <!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Data Extraction Studio</title><style>
                :root{--bg:#fbf8f0;--ink:#352d20;--muted:#82765f;--line:#eadfc9;--gold:#bd8b2f;--deep:#8d641e;--panel:#fffdf8;--soft:#f4e8c9}
                *{box-sizing:border-box}body{margin:0;background:radial-gradient(circle at 8% 0,#f3e7c9,transparent 28%),var(--bg);color:var(--ink);font:15px/1.6 Inter,system-ui,sans-serif}main{max-width:1400px;margin:auto;padding:30px 22px}.hero{padding:32px;border-radius:24px;color:#fffaf0;background:linear-gradient(118deg,#514126,#82612d 55%,#bd8b2f)}h1{font-size:36px;margin:0}.hero p{color:#f7edda}.card{background:var(--panel);border:1px solid var(--line);border-radius:18px;padding:20px;margin:18px 0;box-shadow:0 12px 30px #563e190c}.pill{display:inline-block;padding:5px 10px;border-radius:99px;background:var(--soft);color:var(--deep);font-size:12px;font-weight:800}.tablewrap{overflow:auto;max-height:650px}table{border-collapse:collapse;width:100%;min-width:850px}th,td{text-align:left;padding:11px;border-bottom:1px solid var(--line);vertical-align:top}th{color:#806b43;font-size:12px;text-transform:uppercase}td{max-width:280px;overflow-wrap:anywhere}tbody tr:hover{background:#fbf5e8}.url{font-size:12px;color:var(--deep)}a{color:var(--deep)}code{background:#f7f0e1;padding:4px 7px;border-radius:6px}.muted{color:var(--muted)}</style></head><body><main>
                <header class="hero"><h1>Data Extraction Studio</h1><p>Turn selected parts of archived pages into reusable structured records. CSS selectors run locally in Java; no second page download is performed.</p></header>
                <section class="card"><span class="pill">Recipe: __NAME__</span><p>__DESCRIPTION__</p><p class="muted">Records: __RECORDS__ · Pages without an archived HTML snapshot: __MISSING__</p><a href="extracted-data.csv">Download CSV</a> · <a href="extracted-data.json">Download JSON</a></section>
                <section class="card"><h2>Recipe Builder</h2><p class="muted">Create a reusable CSS-selector recipe in your browser. This page downloads a JSON file; the next Java crawl run executes the recipe against archived HTML.</p>
                <label>Recipe name <input id="recipeName" value="custom-extraction" style="padding:9px;border:1px solid var(--line);border-radius:9px;background:#fffefa"></label>
                <label style="display:block;margin-top:10px">Description <input id="recipeDescription" value="Custom structured extraction" style="width:min(100%,620px);padding:9px;border:1px solid var(--line);border-radius:9px;background:#fffefa"></label>
                <div id="builderFields" style="margin-top:16px"></div><div class="actions"><button id="addField" type="button">Add field</button><button class="primary" id="downloadRecipe" type="button">Download recipe JSON</button></div><p id="builderStatus" class="muted" role="status" aria-live="polite"></p>
                <p class="muted">Use CSS selectors in the selector box. Attributes can be <code>text</code>, <code>html</code>, <code>href</code>, <code>src</code>, <code>content</code> or another DOM attribute.</p></section>
                <section class="card"><h2>Configured extraction fields</h2><div class="tablewrap"><table><thead><tr><th>Field</th><th>CSS selector</th><th>Attribute</th><th>Multiple</th><th>Required</th></tr></thead><tbody>__FIELDS__</tbody></table></div></section>
                <section class="card"><h2>Extraction preview</h2><div class="tablewrap"><table><thead><tr>__HEADERS__</tr></thead><tbody>__ROWS__</tbody></table></div></section>
                <section class="card"><h2>Run the recipe</h2><p>Save your downloaded JSON file into the project, then use:</p><code>mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --profile extract --recipe path/to/your-recipe.json"</code></section>
                </main><script>
                const builder=document.getElementById('builderFields');
                function makeField(seed={}){
                  const row=document.createElement('div');row.className='field-row';
                  const name=document.createElement('input');name.placeholder='field_name';name.value=seed.name||'';name.setAttribute('aria-label','Field name');
                  const selector=document.createElement('input');selector.placeholder='CSS selector, e.g. h1';selector.value=seed.selector||'';selector.setAttribute('aria-label','CSS selector');
                  const attribute=document.createElement('input');attribute.placeholder='text / href / content';attribute.value=seed.attribute||'text';attribute.setAttribute('aria-label','Attribute');
                  const multi=document.createElement('input');multi.type='checkbox';multi.checked=!!seed.multiple;multi.setAttribute('aria-label','Multiple matches');
                  const required=document.createElement('input');required.type='checkbox';required.checked=!!seed.required;required.setAttribute('aria-label','Required field');
                  const remove=document.createElement('button');remove.type='button';remove.textContent='Remove';remove.addEventListener('click',()=>row.remove());
                  row.append(name,selector,attribute,multi,required,remove);builder.append(row);
                }
                makeField({name:'title',selector:'h1',attribute:'text',required:true});
                makeField({name:'apply_url',selector:'a.apply[href]',attribute:'href'});
                document.getElementById('addField').addEventListener('click',()=>makeField());
                document.getElementById('downloadRecipe').addEventListener('click',()=>{
                  const fields=[...builder.children].map(row=>{const inputs=row.querySelectorAll('input');return {name:inputs[0].value.trim(),selector:inputs[1].value.trim(),attribute:inputs[2].value.trim()||'text',multiple:inputs[3].checked,required:inputs[4].checked};});
                  if(!fields.length||fields.some(f=>!f.name||!f.selector)){document.getElementById('builderStatus').textContent='Add at least one field and provide both a field name and CSS selector for every row.';return;}
                  const recipe={name:document.getElementById('recipeName').value.trim()||'custom-extraction',description:document.getElementById('recipeDescription').value.trim(),fields};
                  const blob=new Blob([JSON.stringify(recipe,null,2)],{type:'application/json'});const url=URL.createObjectURL(blob);const a=document.createElement('a');a.href=url;a.download=recipe.name.toLowerCase().replace(/[^a-z0-9_-]+/g,'-')+'.json';document.body.append(a);a.click();a.remove();URL.revokeObjectURL(url);document.getElementById('builderStatus').textContent='Recipe downloaded. Pass its file path with --recipe on the next crawl run.';
                });
                </script></body></html>
                """;
        StringBuilder fields = new StringBuilder();
        for (ExtractionField f : recipe.fields()) fields.append("<tr><td>").append(escape(f.name())).append("</td><td><code>")
                .append(escape(f.selector())).append("</code></td><td>").append(escape(f.attribute())).append("</td><td>")
                .append(f.multiple()).append("</td><td>").append(f.required()).append("</td></tr>");
        html = html.replace("__NAME__", escape(recipe.name())).replace("__DESCRIPTION__", escape(recipe.description()))
                .replace("__RECORDS__", String.valueOf(records.size())).replace("__MISSING__", String.valueOf(missingSnapshots))
                .replace("__FIELDS__", fields.toString()).replace("__HEADERS__", headers.toString()).replace("__ROWS__", rows.toString());
        Files.writeString(file, html, StandardCharsets.UTF_8);
    }

    private String applyRegex(String value, String regex) {
        if (regex == null || regex.isBlank()) return value;
        try {
            Matcher matcher = Pattern.compile(regex).matcher(value);
            if (!matcher.find()) return "";
            return matcher.groupCount() > 0 ? matcher.group(1) : matcher.group();
        } catch (Exception e) { return ""; }
    }
    private static String normalize(String s) { return s == null ? "" : s.replaceAll("\\s+", " ").trim(); }
    private static String csv(String value) {
        if (value == null) return "\"\"";
        String s = value.replace("\r", " ").replace("\n", " ");
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    public record ExtractionRecord(String url, String title, Map<String, String> values, List<String> missingRequired) { }
    public record ExtractionResult(String recipeName, int records, int missingSnapshots, Path csv, Path report) { }
}
