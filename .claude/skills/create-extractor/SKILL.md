---
name: create-extractor
description: Create a custom full content extractor in mercuryparser for one site, starting from the seven standard tests. Use when asked to add an extractor or parser for a site, or to fix full content for a site that has no extractor yet.
argument-hint: <article-url>
---

Create a full content extractor for $ARGUMENTS.

An extractor is for one site's quirks. If the cause is a platform or markup pattern that many sites share, say so before going further, since that belongs in the generic parser.

## 1. Scaffold

```sh
ruby .claude/skills/create-extractor/scaffold.rb <article-url>
```

It saves the page as a fixture, registers an empty extractor, and writes `<Host>ExtractorTest` with seven failing tests. Extractors are matched on the feed's link, so if the script reports a redirect from another of the site's own hosts, add that host to `supportedDomains`. Never add a shared one, such as a link shortener or `feeds.feedburner.com`. If it stops, report why. Don't fetch the page another way or write these files by hand: a page the script can't fetch usually can't be fetched by the app either.

Check the fixture for tokens or personal data outside script tags before committing it.

## 2. Fill in the tests

Replace each `TODO` with what a reader sees on the page, taken from the fixture and never from the parser's output. Keep all seven tests. If the site has no such field, assert `null`.

Then add tests for what the generic parser got wrong on this page, and for anything that must be removed.

Run them. Only `is selected properly` should pass:

```sh
./gradlew :mercuryparser:test --tests '*<Host>ExtractorTest'
```

## 3. Fill in the extractor

- Prefer meta tags, then semantic HTML (`article`, `time[datetime]`), then CSS classes. Avoid generated class names.
- Read meta tags with `attr("meta[name=\"og:title\"]", "value")`, even when the page uses `property` and `content`.
- Use one selector per field unless pages on the site really differ.
- Leave out a field the site doesn't have.
- Use `clean` to remove elements and `transform` to rewrite them. Look in `extractors/custom` for examples of a specific technique, not for a file to copy.
- The generic cleaner runs on the selected content. If it removes something, find out which rule did it before setting `defaultCleaner = false`.

## 4. Check the result

Run `./gradlew :mercuryparser:test`, then read the extracted content from start to finish against the page. Look for missing sections, images and captions, and for leftover related links, share buttons or newsletter forms.

Report what each field returns, what the generic parser got wrong, and anything still imperfect. Ask whether anything should change before committing.
