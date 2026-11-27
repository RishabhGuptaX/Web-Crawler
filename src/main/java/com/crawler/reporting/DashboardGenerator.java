package com.crawler.reporting;

import com.crawler.graph.CrawlGraph;
import com.crawler.metrics.CrawlMetrics;
import com.crawler.model.CrawlEdge;
import com.crawler.model.PageResult;
import com.crawler.treasure.TreasureHunt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Generates a self-contained static report; crawled fields are JSON encoded and rendered as text. */
public final class DashboardGenerator {
    public Path generate(Path directory, List<PageResult> pages, List<CrawlEdge> edges,
                         CrawlMetrics metrics, Map<String, Long> bloom,
                         List<TreasureHunt.Match> matches) throws IOException {
        Files.createDirectories(directory);
        CrawlGraph.GraphData graph = CrawlGraph.from(pages, edges, 250);
        Path output = directory.resolve("index.html");
        Files.writeString(output, template().replace("__DATA__", toJson(pages, graph, matches, metrics, bloom)), StandardCharsets.UTF_8);
        return output;
    }

    private String toJson(List<PageResult> pages, CrawlGraph.GraphData graph, List<TreasureHunt.Match> matches,
                          CrawlMetrics metrics, Map<String, Long> bloom) {
        StringBuilder json = new StringBuilder("{\"pages\":[");
        for (int i = 0; i < pages.size(); i++) {
            PageResult p = pages.get(i);
            if (i > 0) json.append(',');
            json.append("{\"url\":").append(q(p.url().toString()))
                    .append(",\"finalUrl\":").append(q(p.finalUrl() == null ? "" : p.finalUrl().toString()))
                    .append(",\"title\":").append(q(p.title()))
                    .append(",\"text\":").append(q(p.text()))
                    .append(",\"status\":").append(p.statusCode())
                    .append(",\"state\":").append(q(p.status().name()))
                    .append(",\"depth\":").append(p.depth())
                    .append(",\"duration\":").append(p.fetchDurationMillis())
                    .append(",\"fingerprint\":").append(q(p.fingerprint()))
                    .append(",\"duplicateContent\":").append(p.duplicateContent())
                    .append(",\"error\":").append(q(p.error()))
                    .append(",\"links\":").append(p.outgoingLinks().size()).append(",\"outgoingUrls\":[");
            for (int linkIndex=0; linkIndex<p.outgoingLinks().size(); linkIndex++) { if (linkIndex>0) json.append(','); json.append(q(p.outgoingLinks().get(linkIndex).toString())); }
            json.append("]}");
        }
        json.append("],\"nodes\":[");
        for (int i = 0; i < graph.nodes().size(); i++) {
            CrawlGraph.Node n = graph.nodes().get(i);
            if (i > 0) json.append(',');
            json.append("{\"id\":").append(q(n.id())).append(",\"title\":").append(q(n.title()))
                    .append(",\"depth\":").append(n.depth()).append(",\"status\":").append(q(n.status())).append('}');
        }
        json.append("],\"edges\":[");
        for (int i = 0; i < graph.edges().size(); i++) {
            CrawlGraph.Edge e = graph.edges().get(i);
            if (i > 0) json.append(',');
            json.append("{\"source\":").append(q(e.source())).append(",\"target\":").append(q(e.target())).append('}');
        }
        json.append("],\"matches\":[");
        for (int i = 0; i < matches.size(); i++) {
            TreasureHunt.Match m = matches.get(i);
            if (i > 0) json.append(',');
            json.append("{\"url\":").append(q(m.url())).append(",\"title\":").append(q(m.title()))
                    .append(",\"snippet\":").append(q(m.snippet())).append(",\"depth\":").append(m.depth()).append('}');
        }
        json.append("],\"metrics\":{")
                .append("\"discovered\":").append(metrics.discovered())
                .append(",\"scheduled\":").append(metrics.scheduledCount())
                .append(",\"processed\":").append(metrics.processedCount())
                .append(",\"success\":").append(metrics.successCount())
                .append(",\"failed\":").append(metrics.failedCount())
                .append(",\"duplicateUrls\":").append(metrics.duplicateUrlCount())
                .append(",\"duplicateContent\":").append(metrics.duplicateContentCount())
                .append(",\"retries\":").append(metrics.retryCount())
                .append(",\"robotsBlocked\":").append(metrics.robotsBlockedCount())
                .append(",\"durationMs\":").append(metrics.durationMillis())
                .append(",\"avgFetchMs\":").append(String.format(Locale.ROOT, "%.2f", metrics.avgFetchMillis()))
                .append(",\"pagesPerSecond\":").append(String.format(Locale.ROOT, "%.2f", metrics.pagesPerSecond()))
                .append(",\"queued\":").append(metrics.queued()).append(",\"inFlight\":").append(metrics.inFlight())
                .append("},\"statusCounts\":").append(mapJson(metrics.statusCounts()))
                .append(",\"depthCounts\":").append(mapJson(metrics.depthCounts()))
                .append(",\"bloom\":{")
                .append("\"checks\":").append(bloom.getOrDefault("checks", 0L))
                .append(",\"positives\":").append(bloom.getOrDefault("positives", 0L))
                .append(",\"falsePositives\":").append(bloom.getOrDefault("falsePositives", 0L))
                .append(",\"memoryBytes\":").append(bloom.getOrDefault("memoryBytes", 0L))
                .append(",\"bits\":").append(bloom.getOrDefault("bits", 0L))
                .append(",\"hashes\":").append(bloom.getOrDefault("hashes", 0L))
                .append("},\"graphTruncated\":").append(graph.truncated()).append('}');
        return json.toString();
    }

    private String mapJson(Map<Integer, Long> values) {
        StringBuilder out = new StringBuilder("{");
        int i = 0;
        for (var e : values.entrySet()) {
            if (i++ > 0) out.append(',');
            out.append(q(String.valueOf(e.getKey()))).append(':').append(e.getValue());
        }
        return out.append('}').toString();
    }

    private String q(String value) {
        if (value == null) return "null";
        StringBuilder out = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '<' -> out.append("\\u003c");
                case '>' -> out.append("\\u003e");
                case '&' -> out.append("\\u0026");
                default -> {
                    if (c == 0x2028) out.append("\\u2028");
                    else if (c == 0x2029) out.append("\\u2029");
                    else if (c < 32) out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.append('"').toString();
    }

    private String template() {
        return """
                <!doctype html>
                <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                <title>Advanced Web Crawler Report</title><style>
                :root{color-scheme:light;--bg:#fbf8f0;--ink:#352d20;--muted:#82765f;--line:#eadfc9;--panel:#fffdf8;--panel-soft:#f7f0e1;--gold:#bd8b2f;--gold-deep:#8d641e;--gold-bright:#dfb95f;--gold-pale:#f4e8c9;--bronze:#9c7137;--olive:#887544;--clay:#9a7055;--shadow:0 14px 38px rgba(86,62,25,.09)}
                *{box-sizing:border-box}html{scroll-behavior:smooth;scroll-padding-top:16px}body{margin:0;background:radial-gradient(circle at 8% 0,#f3e7c9 0,transparent 27%),radial-gradient(circle at 95% 12%,#fff5df 0,transparent 25%),var(--bg);color:var(--ink);font:15px/1.6 Inter,ui-sans-serif,system-ui,-apple-system,Segoe UI,sans-serif}
                main{max-width:1480px;margin:auto;padding:30px 26px 60px}.hero{position:relative;overflow:hidden;padding:36px 40px;border-radius:27px;color:#fffaf0;background:linear-gradient(118deg,#514126 0%,#82612d 48%,#b88a39 100%);box-shadow:0 22px 54px rgba(101,74,29,.22)}
                .hero:after{content:"";position:absolute;width:330px;height:330px;border:1px solid #fff5db55;border-radius:50%;right:8%;top:-190px;box-shadow:0 0 0 38px #fff5db12,0 0 0 78px #fff5db09}.eyebrow{font-size:11px;letter-spacing:.17em;text-transform:uppercase;font-weight:800;color:#f1d99d}.hero h1{font-size:clamp(28px,4vw,43px);line-height:1.1;margin:10px 0;color:#fffdf7}.hero p{color:#f7edda;max-width:760px;margin:0}.hero-meta{display:flex;flex-wrap:wrap;gap:9px;margin-top:22px}.hero-meta span{padding:6px 11px;border:1px solid #fff1d45a;border-radius:99px;background:#fff8e91c;font-size:12px;color:#fff8e9}
                nav{display:flex;flex-wrap:wrap;gap:8px;margin:18px 0 22px}nav a{padding:9px 14px;border-radius:11px;text-decoration:none;background:#fffdf8;border:1px solid var(--line);color:#655331;font-size:13px;font-weight:700;box-shadow:0 3px 10px rgba(86,62,25,.035)}nav a:hover{background:var(--gold-pale);border-color:#d9bd7d;color:var(--gold-deep)}
                h1,h2,h3{letter-spacing:-.025em}h2{font-size:20px;margin:0 0 5px;color:#493b25}h3{margin:0 0 8px}.section-sub{color:var(--muted);font-size:13px;margin:0 0 16px}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(165px,1fr));gap:13px}.card,section{background:var(--panel);border:1px solid var(--line);border-radius:19px;padding:20px;margin:14px 0;box-shadow:var(--shadow)}.metric{font-size:29px;font-weight:850;letter-spacing:-.045em;color:#6b4b18}.muted{color:var(--muted)}.card .muted{font-size:12px;font-weight:750;text-transform:uppercase;letter-spacing:.055em}.card:nth-child(4n+1){border-top:3px solid #bd8b2f}.card:nth-child(4n+2){border-top:3px solid #dfb95f}.card:nth-child(4n+3){border-top:3px solid #9c7137}.card:nth-child(4n){border-top:3px solid #d8c18f}
                input{background:#fffefa;color:var(--ink);border:1px solid #e4d6b9;padding:11px 14px;border-radius:12px;width:min(100%,470px);outline:none}input:focus{border-color:var(--gold);box-shadow:0 0 0 3px #bd8b2f22}table{width:100%;border-collapse:collapse}th,td{text-align:left;padding:12px;border-bottom:1px solid var(--line);vertical-align:top}th{color:#806b43;font-size:12px;text-transform:uppercase;letter-spacing:.065em}tbody tr:hover{background:#fbf5e8}td a{color:#89621e;overflow-wrap:anywhere}.scroll{overflow:auto;max-height:560px}.status-ok{color:#76602e;font-weight:800}.status-bad{color:#92684d;font-weight:800}svg{width:100%;height:460px;background:linear-gradient(135deg,#fffdf7,#f6edda);border:1px solid var(--line);border-radius:15px}.node{cursor:pointer;stroke:#fffaf0;stroke-width:2}.edge{stroke:#b9a477;stroke-width:1.5;opacity:.8}.pill{color:var(--muted);font-size:12px}.snippet{white-space:pre-wrap;color:#68583d}.toolbar{display:flex;flex-wrap:wrap;gap:10px;align-items:center;margin:14px 0}.toolbar button{border:1px solid #ddc58f;background:#f4e8c9;color:#74531f;padding:9px 14px;border-radius:11px;font-weight:750;cursor:pointer}.toolbar button:hover{background:#ecd9a9}.chartbar{height:9px;border-radius:99px;background:linear-gradient(90deg,#b9872d,#e1c276)}
                a{transition:color .15s ease,background .15s ease}#detail{margin-top:18px;padding:16px;border-radius:13px;background:#faf4e6;border:1px solid #eee2c9}#matches .card{box-shadow:none;background:#fffaf0;border-top:2px solid #d5b66c}.footer{color:var(--muted);font-size:12px;text-align:center;margin-top:26px}@media(max-width:680px){main{padding:14px}.hero{padding:26px 22px;border-radius:21px}.card,section{padding:15px}.metric{font-size:24px}th,td{padding:8px;font-size:12px}}
                </style></head><body><main><header class="hero"><div class="eyebrow">Crawler intelligence · Run report</div><h1>Advanced Web Crawler</h1><p>Explore crawl performance, inspect discovered pages, trace the link graph and review deduplication insights in one place.</p><div class="hero-meta"><span>Java 17+</span><span>Breadth-first crawling</span><span>Bloom + exact deduplication</span><span>Static end-of-crawl snapshot</span></div></header>
                <nav><a href="#overview">Overview</a><a href="#pages">Pages</a><a href="#treasure">Treasure Hunt</a><a href="#crawlmap">Crawl Map</a><a href="#metricsSection">Engineering Metrics</a><a href="visual-intelligence.html">Visual Intelligence</a><a href="profiles.html">Goal Profiles</a><a href="monitoring.html">Watchtower</a><a href="extraction-studio.html">Extraction Studio</a><a href="website-audit.html">Website Audit</a><a href="#exports">Exports</a></nav>
                <section id="overview"><h2>Run overview</h2><p class="section-sub">Key measurements from this crawl run.</p><div id="metrics" class="grid"></div></section><section id="pages"><h2>Discovered pages</h2><p class="section-sub">Search, inspect status and open individual page details.</p><div class="toolbar"><input id="filter" type="search" placeholder="Filter URL, title, text or status"><span id="pageCount" class="muted"></span></div>
                <div class="scroll"><table><thead><tr><th>Page</th><th>Status</th><th>Depth</th><th>Time</th><th>Links</th></tr></thead><tbody id="pageRows"></tbody></table></div><div id="detail" class="muted"></div></section>
                <section id="treasure"><h2>Treasure Hunt</h2><p>Matches for the configured keyword or phrase</p><div id="matches"></div></section>
                <section id="crawlmap"><h2>Crawl Map</h2><p>Directed hyperlinks among fetched pages. Large graphs are limited to 250 nodes.</p><svg id="graph" viewBox="0 0 1000 460" role="img" aria-label="Crawl link graph"></svg><div id="graphHelp" class="pill"></div></section>
                <section id="metricsSection"><h2>Engineering metrics and deduplication</h2><div id="breakdown" class="muted"></div><div id="charts" class="grid"></div><div id="bloom" class="muted"></div></section>
                <section id="exports"><h2>Exports</h2><p><a href="pages.csv">Download pages.csv</a> · <a href="treasure-hunt.csv">Download treasure-hunt.csv</a> · <a href="monitoring-changes.csv">Monitoring changes</a> · <a href="extracted-data.csv">Extracted data</a> · <a href="website-audit.csv">Website audit</a></p></section><p class="footer">Advanced Web Crawler with Intelligent Deduplication · Generated report, not a live dashboard.</p></main>
                <script>const DATA=__DATA__;const $=id=>document.getElementById(id);const cell=(tag,text,cls)=>{const e=document.createElement(tag);e.textContent=String(text??'');if(cls)e.className=cls;return e;};
                const m=DATA.metrics;[['Discovered',m.discovered],['Scheduled',m.scheduled],['Processed',m.processed],['Successful',m.success],['Failed',m.failed],['Duplicate URLs',m.duplicateUrls],['Duplicate content',m.duplicateContent],['Retries',m.retries],['Robots blocked',m.robotsBlocked],['Duration',m.durationMs+' ms'],['Avg fetch',m.avgFetchMs+' ms'],['Pages/sec',m.pagesPerSecond]].forEach(([k,v])=>{const c=cell('div','');c.className='card';c.append(cell('div',k,'muted'),cell('div',v,'metric'));$('metrics').append(c);});
                function renderPages(){const q=$('filter').value.toLowerCase();const rows=DATA.pages.filter(p=>(p.url+' '+p.title+' '+p.text+' '+p.state).toLowerCase().includes(q));$('pageRows').replaceChildren();$('pageCount').textContent=rows.length+' of '+DATA.pages.length+' pages';rows.forEach(p=>{const tr=document.createElement('tr'),td=cell('td',''),a=cell('a',p.title||p.url);a.href=p.url;a.target='_blank';a.rel='noopener noreferrer';td.append(a,cell('div',p.url,'pill'));tr.append(td,cell('td',p.status+' '+p.state,p.state==='SUCCESS'?'status-ok':'status-bad'),cell('td',p.depth),cell('td',p.duration+' ms'),cell('td',p.links));tr.addEventListener('click',()=>{$('detail').replaceChildren(cell('h3',p.title||p.url),cell('p',p.url),cell('p','Fingerprint: '+p.fingerprint),cell('p',p.error||'No fetch error'),cell('p',p.text.slice(0,1600),'snippet'));const linkList=cell('ul','');p.outgoingUrls.forEach(url=>{const li=cell('li',''),a=cell('a',url);a.href=url;a.target='_blank';a.rel='noopener noreferrer';li.append(a);linkList.append(li);});$('detail').append(cell('h4','Outgoing links'),linkList);});$('pageRows').append(tr);});}$('filter').addEventListener('input',renderPages);renderPages();
                $('matches').replaceChildren(cell('p',DATA.matches.length+' matching page(s) recorded.'));if(!DATA.matches.length)$('matches').append(cell('p','No keyword matches were recorded.'));DATA.matches.forEach(x=>{const d=cell('div','');d.className='card';d.append(cell('strong',x.title||x.url),cell('p',x.url),cell('p',x.snippet,'snippet'));$('matches').append(d);});
                $('bloom').textContent='Bloom checks: '+DATA.bloom.checks+' · positives: '+DATA.bloom.positives+' · observed false positives: '+DATA.bloom.falsePositives+' · bits: '+DATA.bloom.bits+' · hashes/check: '+DATA.bloom.hashes+' · bit-array memory: '+DATA.bloom.memoryBytes+' bytes. Exact URL set remains authoritative.';
                $('breakdown').textContent='HTTP status counts: '+JSON.stringify(DATA.statusCounts)+' · Depth distribution: '+JSON.stringify(DATA.depthCounts)+' · Currently queued: '+m.queued+' · In-flight requests: '+m.inFlight;
                [['Depth distribution',DATA.depthCounts],['HTTP status',DATA.statusCounts]].forEach(([title,items])=>{const box=cell('div','');box.className='card';box.append(cell('strong',title));const pairs=Object.entries(items),max=Math.max(1,...pairs.map(x=>Number(x[1])));pairs.forEach(([label,value])=>{const wrap=cell('div','');wrap.style.margin='8px 0';wrap.append(cell('span',label+': '+value));const bar=cell('div','');bar.style.height='8px';bar.style.borderRadius='6px';bar.className='chartbar';bar.style.width=(Number(value)/max*100)+'%';wrap.append(bar);box.append(wrap);});$('charts').append(box);});
                const svg=$('graph'),ns='http://www.w3.org/2000/svg',nodes=DATA.nodes,pos=new Map();svg.setAttribute('viewBox','0 0 1000 '+Math.max(460,Math.ceil(nodes.length/10)*75+50));nodes.forEach((n,i)=>pos.set(n.id,{x:55+(i%10)*98,y:35+Math.floor(i/10)*75}));
                const defs=document.createElementNS(ns,'defs'),marker=document.createElementNS(ns,'marker'),arrow=document.createElementNS(ns,'path');marker.setAttribute('id','arrow');marker.setAttribute('markerWidth','8');marker.setAttribute('markerHeight','8');marker.setAttribute('refX','6');marker.setAttribute('refY','3');marker.setAttribute('orient','auto');marker.setAttribute('markerUnits','strokeWidth');arrow.setAttribute('d','M0,0 L0,6 L7,3 z');arrow.setAttribute('fill','#b69a63');marker.append(arrow);defs.append(marker);svg.append(defs);
                DATA.edges.forEach(e=>{const a=pos.get(e.source),b=pos.get(e.target);if(!a||!b)return;const line=document.createElementNS(ns,'line');line.setAttribute('x1',a.x);line.setAttribute('y1',a.y);line.setAttribute('x2',b.x);line.setAttribute('y2',b.y);line.setAttribute('class','edge');line.setAttribute('marker-end','url(#arrow)');svg.append(line);});
                nodes.forEach(n=>{const p=pos.get(n.id),g=document.createElementNS(ns,'g'),c=document.createElementNS(ns,'circle'),t=document.createElementNS(ns,'text');c.setAttribute('cx',p.x);c.setAttribute('cy',p.y);c.setAttribute('r','15');c.setAttribute('class','node');c.setAttribute('fill',n.status==='SUCCESS'?'#a77b2f':(n.status==='NOT_FETCHED'?'#d2b66f':'#8f6844'));t.setAttribute('x',p.x);t.setAttribute('y',p.y+29);t.setAttribute('fill','#6f5a35');t.setAttribute('font-size','10');t.setAttribute('text-anchor','middle');t.textContent='D'+n.depth;g.append(c,t);g.addEventListener('click',()=>{const a=document.createElement('a');a.href=n.id;a.target='_blank';a.rel='noopener noreferrer';a.textContent=n.title||n.id;$('detail').replaceChildren(a);});svg.append(g);});
                $('graphHelp').textContent=DATA.graphTruncated?'Graph truncated to keep the visualization readable.':'Showing '+nodes.length+' fetched page nodes and '+DATA.edges.length+' directed edges.';
                </script></body></html>
                """;
    }
}
