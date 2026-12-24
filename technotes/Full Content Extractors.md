# Full Content Extractors

Full content comes from `:mercuryparser`. The generic parser handles most sites. Add a custom extractor when it gets one site wrong; fix the generic parser only when the same problem shows up across many sites.

## Adding an extractor

Run `/create-extractor <article-url>`, or without Claude Code:

```sh
ruby .claude/skills/create-extractor/scaffold.rb <article-url>
```

The script saves the page as a fixture, registers an empty extractor, and writes the seven standard tests. The steps from there are in `.claude/skills/create-extractor/SKILL.md`.

## Changing the generic parser

Passing tests aren't enough here, because most extractors have no content tests. Compare the parsed output of every fixture before and after the change.
