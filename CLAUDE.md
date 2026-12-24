# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Linked Eurostat (historically "estatwrap") is a Java web application that serves
Eurostat's statistics as Linked Data. It fetches from Eurostat's SDMX 3.0 /
dissemination API on each request and converts the response to RDF. It serves
RDF and human-readable HTML, and a small SPARQL endpoint over those documents.

Deployed at **https://wunderfacts.com/eurostat/** (Tomcat behind a reverse
proxy). The old host `estatwrap.ontologycentral.com` was deactivated on
2026-12-09 and now shows a static "Retired" page; do not link to it.

It is one of the `linked-*` family: read `../linked-family/checklist.md` and
`../linked-family/checklist-statistics.md` before changing conventions.

## Build Commands

```bash
mvn clean package war:war -DskipTests   # WAR for Tomcat
mvn clean package -DskipTests           # executable JAR with dependencies (CLI)
mvn compile
mvn test
mvn test -Dtest=TestClassName
```

Some tests call Eurostat (`ToCTest`, `CreateToCTest`, `TestEncoding`); the rest
run offline, for example `mvn -o test -Dtest='DaTurtleTest,UpstreamHealthTest'`.

### Versions

`MAJOR.MINOR.PATCH+COMMIT`, counted from the commit messages at build time by
`bin/semver.sh` (the family's scheme): `#major` or `#minor` in a message raises that
number, any other commit the patch. `-dirty` marks a build from uncommitted changes. It
shows in `/index`, the landing page's footer and the User-Agent. The build needs a full
git checkout. The POM's `1.0.0-SNAPSHOT` only names the artifacts.

## Architecture

### Routes (`src/main/webapp/WEB-INF/web.xml`)

| Path | Servlet | Serves |
|---|---|---|
| `/da/{id}` | `DaServlet` | observations (Data Cube), from SDMX 3.0 data as TSV; dimension filters passed through to Eurostat |
| `/ds/{id}` | `DsServlet` | data structure definition |
| `/df/{id}` | `DfServlet` | dataflow |
| `/dc/{id}` | `DcServlet` | data constraint |
| `/cs/{id}` | `CsServlet` | concept scheme |
| `/cl/{id}` | `ClServlet` | code list |
| `/toc.html`, `/toc.rdf` | `TocServlet` | Eurostat table of contents |
| `/codelists.html`, `/codelists.rdf` | `CodelistsServlet` | codelist inventory |
| `/comext/da/{id}`, `/comext/ds/{id}`, `/comext/cl/{id}` | `ComextServlet` | Eurostat Comext (EU trade in goods, its own SDMX 3.0 API), as Turtle: observations of one reporter with codes and units described inline; structure; code list. See `uri-templates.md` |
| `/feed.rdf` | `FeedServlet` | Eurostat update feed as RSS 1.0 |
| `/sparql` | `SparqlServlet` | Jena ARQ over the `FROM` graphs, fetched back through this wrapper |
| `/index`, `/index.ttl`, `/index.rdf` | `IndexServlet` | the wrapper (`#estatwrap`, the agent every document is attributed to), catalog, datasets, search templates; from `src/main/resources/index.ttl` |
| `/search?q=` | `SearchServlet` | datasets by the words of their title, as Turtle; from the titles loaded at startup (`Listener.TITLES`) |
| `/routes`, `/routes.json`, `/routes.ttl` | `RoutesServlet` | every route, read from the servlet mappings; describe a new one in `RoutesServlet.ABOUT` (`RoutesServletTest` fails otherwise) |
| `/status`, `/status.json` | `StatusServlet` | what the wrapper has seen of Eurostat (`UpstreamHealth`) |
| `/id/{id}`, `/page/{id}`, `/vis/timeline` | `IdentifierServlet`, `PageServlet`, `TimelineServlet` | HTML landing page, dataset page, old ProtoVis timeline |

Filters on `/*`: `CorsFilter`, `RootConnegFilter` (`/` with an RDF `Accept`: 303 to
`index`), then `RateLimitFilter` (per-address limits, plus
a daily SPARQL limit; client IP is the last `X-Forwarded-For` value; bearer keys
from `keys-dir` / `api-keys`, filled in from `~/.m2/settings.xml` at build time).

### Conversion (`com.ontologycentral.estatwrap.convert`)

- `Da` streams observations to RDF/XML or Turtle. `MAX_ROWS` and `MAX_COLS`
  cap the web output, and truncation is stated in the output. The CLI lifts both caps.
- `Comext` writes `/comext/…` Turtle by hand from SDMX-CSV 2.0 data and from
  structure messages read by `Sdmx` (StAX: the product code list `CXT_NC` is 24 MB).
  `ComextServlet` keeps dataflows, structures and code lists a day (Caffeine).
  Units come from the `indicators` code (`Comext.UNITS`); `level` is the one filter
  the wrapper applies itself.
- `Ds`, `Df`, `Dc`, `Cs`, `Cl`, `ToC` run Eurostat's SDMX/XML through the
  XSLT stylesheets in `WEB-INF/*.xsl`, using Saxon-HE.
- Upstream URLs are built in `UrlBuilder` from `ApiConstants`
  (`https://ec.europa.eu/eurostat/api/dissemination/…`).

### URIs

Everything the wrapper mints is written as a relative link (`../ds/{id}#geo`,
`#measure-OBS_VALUE`, `../toc.rdf`), so it works under any host or context path.
Absolute `wunderfacts.com/eurostat/` URLs appear only where a relative one
can't work:
- the `BASE` of example SPARQL queries
- the YASGUI endpoint link
- `rss:link` in the feed, which RSS 1.0 treats as a literal

`DaTurtleTest` asserts that no host name leaks into `/da` output. The bot
User-Agent URI `https://ontologycentral.com/bot#s` stays on ontologycentral.com
(family-wide).

### CLI (`Main`)

`-da`, `-ds`, `-df`, `-dc`, `-cs`, `-cl` take a dataset or codelist id; `-o`
gives the output file (`-` for stdout). Runs without the web caps.

## Development Notes

- Java 17; Jakarta Servlet 6 (Tomcat 11).
- Key libraries: Saxon-HE (XSLT), Jena ARQ (SPARQL), Caffeine (caches,
  rate-limit counters), Commons CLI.
- No checkstyle in the build. Spotless is configured but only runs when invoked.
- Surefire 3.5.4 with `useSystemClassLoader=false`.
- Record user-visible changes in `CHANGELOG.md`.
