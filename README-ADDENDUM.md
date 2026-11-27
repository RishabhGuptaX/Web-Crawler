# Release 1.2.0 additions

See `docs/user-workflows.md` for complete usage and recipe/rules formats.

Quick commands:

```bash
# List available user workflows
mvn exec:java -Dexec.args="--list-profiles"

# Monitor a permitted website and persist page snapshots between runs
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --profile monitor"

# Run custom data extraction against archived HTML
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --profile extract --recipe examples/extraction-recipes/internship-listings.json"

# Audit the pages fetched by the crawl
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --profile audit"

# Combine all three workflows
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --profile monitor,extract,audit --recipe examples/extraction-recipes/internship-listings.json"
```

`--profile`, `--recipe` and `--monitor-rules` are application options handled by `Main`; remaining crawl options are handled by `CommandLineRunner`.
