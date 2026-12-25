# Changelog

## [2026-12-25] /index: the codes are in /ds

- The comment on `da/{id}` says that `ds/{id}` has the codes a dataset uses, with their names, and
  that a code list is needed only where it does not list them. It still sent readers to `cl/geo`.

## [2026-12-24] /ds names the codes a dataset uses

- `/ds/{id}` lists the codes the dataset really has per filter (`sh:in` on the variable, from
  Eurostat's data constraint), with a `skos:notation` and an English `skos:prefLabel` for each,
  and the first and last period. Before, a client had only the full code lists (`cl/geo`: 4,292
  areas, where a dataset has 29) and was refused when it guessed a code the dataset lacks.
- A dimension with too many codes (regions, cities) has their number and one example; the
  document stays below 60,000 characters.
- When Eurostat does not give the codes within 10 seconds, `/ds` is served without them and says so.

## [2026-12-24] Eurostat's passing errors are asked again

- When Eurostat answers 500, the wrapper asks up to twice more, after 0.5 and 1 second, before
  it passes the error on. Its API fails now and then for requests it answers a moment later.
  Every failed attempt is logged and counted in `/status`. No other status is asked again.
- This holds for every request to Eurostat, the table of contents at startup included.
  `/feed.rdf` and `/codelists` now also have the timeouts the other routes have.
- Fixed: `dcterms:modified` in `/comext/da` is a valid `xsd:dateTime` (`+01:00`); it was a
  string with `+0100`.

## [2026-12-24] /search answers in the family's form

- The answer itself is an `as:OrderedCollection` whose `as:orderedItems` is an `rdf:List` of the
  hits, best first, empty where nothing matches; each hit has an `rdfs:label`. App-wunderfacts
  could not read the answer without them.
- A hit is the dataset's structure, `ds/{id}#ds`, which is short and has the filters, not the
  data, which can be many megabytes; `void:inDataset` names the dataset, `da/{id}#ds`.
- The `hydra:Collection` of the datasets at `#members` is unchanged.
- `/index`: the search template is on `index#catalog` (was on `index`), and its comment has an
  example from the words to the figure.

## [2026-12-24] Datasets have their titles; /search finds them

- **New route `/search?q=unemployment`**: the datasets with these words in their English,
  French or German title, or in their code, as Turtle with code, titles and structure; paged
  with `offset` and `count`. `/index` describes it (`index#search-title`).
- `/da/{id}` and `/ds/{id}` give the dataset its `dcterms:title` in English, French and German.
- Fixed: a title with an `&` could lose what stands before it (`/page`).

## [2026-12-24] /index: da/{id} returns observations

- The template `da/{id}` has `hydra:returns` `qb:Observation` beside `qb:DataSet`, so that a
  client looking for observations finds it. Its comment says to read `ds/{id}` first and
  shows a filtered request.

## [2026-12-23] /da: flags also as SDMX's observation status

- Flagged observations have `sdmx-attribute:obsStatus` with SDMX's published code, by the
  rule the statistics wrappers agreed on: b `B` (break), e `E` (estimated), f `F` (forecast),
  i `I` (imputed), p `P` (provisional); one triple per flag, so `be` gives two.
- d, n and u have no such code and are only in `#attr-OBS_FLAG`, which is unchanged. No
  status does not mean "normal": Eurostat states none, or one of these. Missing values get
  no `M`.
- `/ds` lists it as an optional `qb:attribute`.

## [2026-12-23] /da: numbers without their flags; /ds: the dataset's filters

- **Changed: a flagged value is a number.** `/da` wrote `"-1.0 p"`, a string; it is now the
  `xsd:decimal` `-1.0` with `ds/{id}#attr-OBS_FLAG` `cl/obs_flag#code-p`. Confidentiality
  (`: @C`) is `#attr-CONF_STATUS` `cl/conf_status#code-C`. The `rdfs:comment` stays, one per flag.
- **Changed: a missing value has no value triple.** It was the string `":"`; the observation
  is still there and says `: (not available)` in an `rdfs:comment`.
- `/ds/{id}` has the `hydra:search` of the dataset (`../da/{id}#ds`) with its dimensions as
  filters, as at the end of `/da/{id}`.
- `/ds` declares what `/da` has: dimensions are `qb:DimensionProperty` (with a code list also
  `qb:CodedProperty`, before the only type), the range of `#dim-TIME_PERIOD` is `xsd:string`
  (was `xsd:gYear`), of `#measure-OBS_VALUE` `xsd:decimal` (was `xsd:double`).
- Fixed: the CLI's RDF/XML of `-da` was not well-formed (a path as element name).

## [2026-12-23] /index lists the classes of the datasets' members

- Both datasets have `void:class`: `qb:DataSet`, `qb:Observation`,
  `qb:DataStructureDefinition`, `skos:ConceptScheme`, `skos:Concept`. No counts.

## [2026-12-22] /index describes its lookups like the other statistics wrappers

- The `hydra:search` templates are now on `<index>` itself, no longer on the two datasets,
  and have names (`index#search-dataset`, ...). New: `cl/{id}` and `comext/cl/{id}`.
- Every variable has a comment, `sh:pattern` and an example. `reporter` has the property
  `sdmx-dimension:refArea` and `TIME_PERIOD` `sdmx-dimension:refPeriod`, instead of the
  dimensions of DS-045409. `da/{id}` returns `qb:DataSet`.
- The catalog and both datasets have a `dcterms:title`; the dissemination database names
  `toc.rdf` as its `void:rootResource`.
- `/ds`: `#dim-geo` is `rdfs:subPropertyOf` `sdmx-dimension:refArea`, `#dim-TIME_PERIOD` of
  `sdmx-dimension:refPeriod`; the same for `reporter` and `TIME_PERIOD` in `/comext/ds`.
- `/da`: the dataset has its `dcterms:identifier`.

## [2026-12-19] Terms that no vocabulary defines, replaced

- `/df`: `dcat:temporalCoverage` is now `dcterms:temporal`, one period with start and end
  instead of two half-open ones; `dcat:conformsTo` is `dcterms:conformsTo`;
  `dcat:updateDate` is gone (`dcterms:modified` says it).
- `/dc`: `dcat:temporalCoverage` is `dcterms:temporal`. `#dc` no longer has the type
  `qb:DataConstraint`, which Data Cube does not define.
- `toc.rdf`: `dcterms:coverage` with `dcterms:start`, `dcterms:end` is `dcterms:temporal`
  with `dcat:startDate`, `dcat:endDate`.
- The dates of these periods have the type that fits (`xsd:gYear`, `xsd:gYearMonth`,
  `xsd:date`), or none for quarters, half-years and weeks. `/df` and `/dc` called
  everything `xsd:gYear`, months included.
- **Fixed: `toc.rdf` and `toc.html` left out datasets listed below another dataset** (311
  on 2026-12-19, such as `tag00001`). The list loaded at startup (`/status`) left out
  the datasets above them.
- Fixed: timestamps in `/df` are valid `xsd:dateTime` (`+01:00`; Eurostat writes `+0100`).

## [2026-12-19] /routes defines its terms

- The five properties of `/routes` in Turtle (`routes#path`, `#method`, `#type`, `#format`,
  `#param`) are described in the document itself, with label and comment.

## [2026-12-19] /routes: every route, for programs

- **New route `/routes`** (JSON by default, Turtle by `Accept`; also `/routes.json`,
  `/routes.ttl`), as in the sibling wrappers: each route's `name`, `formats` (suffixes) and
  `params`, plus `path`, `types` (media types) and `method`. Read from the servlet mappings,
  so it lists what is deployed. Linked from `/index` and the landing page. Cached five
  minutes, with an `ETag`; not rate-limited.

## [2026-12-19] / sends RDF clients to /index

- A request for `/` whose `Accept` ranks Turtle or RDF/XML above HTML gets a `303` to
  `index` (`RootConnegFilter`, as in the sibling wrappers). Browsers, `*/*` and no
  `Accept` still get the landing page. `/` sends `Vary: Accept`.

## [2026-12-19] The version names the commit

- `/index`, the landing page's footer and the User-Agent show
  `MAJOR.MINOR.PATCH+COMMIT`, counted from the commit messages at build time
  (`bin/semver.sh`, as in the sibling wrappers), instead of `1.0.0-SNAPSHOT`.

## [2026-12-19] /index: the wrapper and its datasets, as RDF

- **New route `/index`** (Turtle by default, RDF/XML by `Accept`; also `/index.ttl`,
  `/index.rdf`), as in the sibling wrappers: the wrapper `index#estatwrap` with its version,
  the catalog `index#catalog`, and the datasets `index#eurostat` and `index#comext` with
  licence, credit and `hydra:search` template. It links to `toc.rdf`, `codelists.rdf` and
  `feed.rdf`. Cached five minutes, with an `ETag`; not rate-limited.
- **Changed: one URI for the wrapper.** Every RDF document now names its agent
  `index#estatwrap` (was `#estatwrap`, a different URI in each document) and says
  `prov:wasAttributedTo` it.

## [2026-12-19] /ds and /cl also as Turtle; code lists no longer mixed up

- **`/ds/{id}` and `/cl/{dim}` answer Turtle** when `Accept` ranks `text/turtle` above
  `application/rdf+xml`. Anything else (no `Accept`, a wildcard, a tie) still gets
  RDF/XML, as does the SPARQL endpoint. Both send `Vary: Accept`. The triples are the
  same, the wrapper's URIs stay relative, and there is no `@base` (`RelativeTurtle`).
  Asked for by app-wunderfacts, whose RDF store cannot read RDF/XML.
- **Fixed: requests at the same time could get each other's content.** `/ds`, `/cl`,
  `/cs`, `/df` and `/dc` each shared one XSLT `Transformer` among all requests, which is
  not thread-safe: overlapping requests failed or returned another document's triples.
  Each request now has its own, from shared `Templates`.
- Tests: `RelativeTurtleTest` (the same triples under two mounts, no host, conversions in
  parallel), offline over answers recorded under `src/test/resources/structure/`;
  `ServletUtilTest` covers the `Accept` header.

## [2026-12-11] Comext: EU trade in goods by partner and product

- **New routes `/comext/da/{dataset}`, `/comext/ds/{dataset}`, `/comext/cl/{codelist}`**
  serve Eurostat's Comext database (its own SDMX 3.0 API) as Turtle, laid out like
  `/da`, `/ds` and `/cl`. Asked for by app-hungary to cross-check the World
  Factbook's trade partners and commodities without UN Comtrade, whose licence
  forbids redistribution. Comext is CC BY 4.0.
- A data document holds one reporter's observations, selected by Comext's codes
  (`reporter`, `partner`, `product`, `flow`, `freq`, `indicators`, `TIME_PERIOD`),
  passed through to Eurostat. `reporter` and a `partner` or `product` are required;
  an unknown parameter is a 400 that lists the dimensions. `level=2|4|6|8` keeps
  product codes of that length and `TOTAL`, which Eurostat cannot select.
- Each observation carries its period (`xsd:gYear`, `xsd:gYearMonth`), its value
  (`xsd:decimal`, unchanged) and a unit (`sdmx-attribute:unitMeasure`) read from the
  `indicators` code: `#unit-EUR` (`skos:exactMatch` QUDT `unit:CCY_EUR`), `#unit-100KG`,
  `#unit-SUPPL`. A missing value gets no value triple, only a comment. The partners,
  products and other codes used are described in the same document (`skos:notation`,
  Comext's en/fr/de names, `rdfs:label` "{name} ({code})"). The document carries
  `dcterms:license`, `dcterms:rights` and `prov:hadPrimarySource`.
- At most 50,000 observations per document (`Comext.MAX_OBS`); a cut is stated in
  the document. Dataflows, structures and code lists are kept a day; the product code
  list (`CXT_NC`, 24 MB upstream) is read by streaming (`Sdmx`, StAX), not XSLT.
- A header without a column the structure names is refused (502 naming it), before
  anything is written. Comext's own 400s (an unknown code) pass through with
  Eurostat's reason.
- Checked against Hungary 2023: Germany takes 25.9% of exports and 22.3% of imports;
  the five largest export headings are 8703, 8507, 8708, 3004, 8471.
- `uri-templates.md` has a Comext section with the template and an example;
  `CLAUDE.md` lists the routes.
- Tests: `ComextTest`, `ComextServletTest`, offline over answers recorded under
  `src/test/resources/comext/`.

## [2026-12-09] Checkstyle removed; CLAUDE.md brought up to date

- **No checkstyle in the build.** It ran Sun's default rules at `validate`
  and never failed the build, but printed about 1,080 warnings each time
  (80-column lines, `final` parameters, Javadoc on everything). 52 of the 63
  `linked-*` wrappers have no checkstyle at all. The README build command
  drops `-Dcheckstyle.skip=true`.
- `CLAUDE.md` now describes the current wrapper: the SDMX 3.0 API, the actual
  routes and filters, relative URIs, the new host, and which tests need the
  network. It used to describe the old bulk-download wrapper with `/data` and
  `/dic`.

## [2026-12-09] Moved to wunderfacts.com/eurostat

- **estatwrap.ontologycentral.com is deactivated**; the wrapper now runs at
  `https://wunderfacts.com/eurostat/`. Every hard-coded absolute link to the old
  host now points there: the `BASE` of the example SPARQL queries (page, `/sparql`
  form, `vis/`), the YASGUI endpoint links, the "via estatwrap" footer links, the
  RSS `rss:link`s in `/feed.rdf`, and the legacy `estatwrap.appspot.com`
  redirects. README and `links.md` updated. Commented-out legacy query strings
  were left alone.
- Dropped two namespace declarations no output used: `cop:`
  (`ontologycentral.com/copernicus/ns#`, in `toc-html.xsl`, `toc-rdf.xsl`) and
  `gaap:` (`edgarwrap.ontologycentral.com/vocab/us-gaap#`, in `df2rdf.xsl`).
- The wrapper's own terms (`ds/{id}#…`, `#measure-OBS_VALUE`, `#code-…`) were
  already relative, so they now resolve under the new host unchanged. The bot
  URI `https://ontologycentral.com/bot#s` stays, as in the rest of the family.
- Tests: `UpstreamHealthTest` takes a wunderfacts URL as its `self` case;
  `DaTurtleTest` also checks that `wunderfacts.com` never appears in the output.

## [2026-12-09] SPARQL limited to 20 queries a day; rate limiter brought in line with the family

- **20 SPARQL queries per day per address**, on top of the 50 requests per 10
  minutes. Bots sending SPARQL queries were most of the traffic, and each query
  fetches its `FROM` graphs from Eurostat through this wrapper. Only a request
  with `query` counts; the empty form does not. Tokens come back one at a time
  (one every 72 minutes), not all at midnight. Exempt ranges and bearer keys skip
  this limit as they skip the other one.
- **Client IP is the LAST `X-Forwarded-For` value** (family checklist, "Loopback
  IS exempt"; `lastForwarded` as in linked-dwd). Taking the first value let any
  client send a fresh address on every request for a fresh budget, or claim an
  exempt range with `X-Forwarded-For: 131.188.0.1`.
- **Every 429 carries `Retry-After`**, the seconds until the next token is back.
- **Counters expire** after one idle window (Caffeine, at most 100,000 addresses
  per limit). The map used to grow with every address ever seen.
- **Self-issued keys** (`keys-dir`, from `keys.dir` in `~/.m2/settings.xml`): a
  bearer key whose `<sha256-hex(key)>.json` exists there and names a principal
  lifts the per-address limits, as in linked-dwd, but gets **500 SPARQL queries
  per day, counted per key** (anyone with a WebID login can issue one, so
  unlimited SPARQL would undo the 20-a-day limit). Static `api-keys`, the exempt
  ranges and loopback stay uncounted. The `ESTATWRAP_API_KEYS` environment
  variable is gone (family checklist).
- **Limiter mapped on `/*`** instead of a list of servlets, so a new route is
  limited without anyone remembering to add it. Not counted: files packaged in the
  webapp (`isStaticFile`, from linked-gebaeudemodell) and `/status`
  (`RateLimitFilter.FREE`). `/` stays counted.

## [2026-11-21] Valid timestamps, truncation stated, relative self-links, plain-text errors

- **Timestamps:** `dcterms:date` was `2026-11-21T18:44:27+0100`, which is not an
  `xsd:dateTime` (Jena warned on every `/da/` document). `Main.ISO8601` now
  writes `+01:00` (`XXX`, was `Z`).
- **Truncation is stated in the provenance record.** When `Da.MAX_ROWS` or
  `MAX_COLS` cuts a dataset, `<#transformation>` gets an `rdfs:comment` saying
  what is missing and which filter gets it. Before, a cut showed only in the
  log. The column cap now keeps the **newest** 80 periods instead of the oldest
  80: periods ascend left to right, so long series used to lose their recent
  data. Status flags follow the kept columns.
- **No absolute self-links in RDF.** `/da/` and the stylesheets for `/cl/`,
  `/cs/`, `/ds/`, `/df/`, `/dc/`, `/toc.rdf`, `/codelists.rdf` and `/feed.rdf`
  pointed at `http://estatwrap.ontologycentral.com/…`, and `/da/` at the static
  `table_of_contents.rdf`. All are now relative (`../toc.rdf`, `../`, `./`, `""`),
  so they follow whatever host serves the document. Exceptions: the
  feed's `rss:link` stays absolute (`https`) for feed readers, and so do the old
  appspot redirects and the SPARQL `BASE` on HTML pages. The publisher text
  names `https://ec.europa.eu/eurostat` instead of the old portal URL and no
  longer names this host.
- **Errors are one `text/plain` line**, e.g. `400 Bad Request: value of geo does
  not match …`, instead of Tomcat's HTML page. They are sent with
  `Cache-Control: no-store`; several servlets set a day's `max-age` before
  fetching, so errors used to be cacheable that long. CORS headers stay. The
  rate limiter's 429 goes the same way and says the limit.
- Tests: `DaTurtleTest` (valid dates, the host, the cut, the newest periods,
  status flags not shifted), `ServletUtilTest`.

## [2026-11-21] `/status` and `/status.json`: what the wrapper has seen of Eurostat

Suggested by linked-regionalstatistik, same shape. There, data calls timed
out for hours while the catalogue answered in under a second, and nothing
showed it.

- `UpstreamHealth` records every upstream call per kind, taken from the URL:
  `data` (SDMX data), `structure` (SDMX structure), `catalogue` (TOC, RSS,
  codelist inventory) and `self` (SPARQL fetching its `FROM` graphs). Each kind
  has its state (`ok`, `failing`, `unknown`), last success, last failure, the
  error and failed URL, and failures in a row.
- Recorded in one place, `HttpClientUtil.respond(conn)`, which replaces
  `getResponseCode()` at all nine servlets' call sites and inside
  `checkResponseCode`. A failure is an exception, a 5xx or a 429. A 400 or 404
  means Eurostat answered. A failure while streaming the body is not recorded,
  since it cannot be told apart from the client hanging up.
- `/status` never calls Eurostat, so it is safe to poll, and is not rate-limited.
  200 when data is servable, 503 when the last `data` call failed. JSON
  (`.json` or no preference) or `text/plain` if ranked higher, else 406;
  `Cache-Control: no-store`.
- It reports the table of contents too: number of datasets, when it was loaded,
  or why it failed. Before, a failed TOC fetch at startup left an empty map until
  the next restart, visible only in the log. That fetch now also goes through
  `HttpClientUtil`, so it has timeouts and the User-Agent.
- Tests, offline: `UpstreamHealthTest`, `StatusServletTest`.

## [2026-11-21] Dimension filters on `/da/{id}`, passed through to Eurostat

Asked for by linked-transit: from a region or city code to its figures without
crawling. `/da/{id}?geo=DE254` (NUTS), `/da/urb_cpop1?cities=DE014C` (Urban
Audit; Nürnberg is `DE014C`, not `DE003C`, which is München) and any other
dimension of the TSV header become Eurostat's `c[dim]=…`. A comma lists
alternatives; `TIME_PERIOD` also takes `ge:`/`gt:`/`le:`/`lt:` and `+` for a
range. Eurostat does the filtering; the wrapper checks the syntax (`DataFilter`)
and answers 400 on a malformed name or value.

- Not offered, by decision: prefix matching (`DE2*`) and filters on the value.
  Eurostat rejects both (HTTP 400, `sw:` and `c[OBS_VALUE]` tested), and doing
  them in the wrapper would drop upstream rows. A client gets a prefix's codes
  from `/dc/{id}` and sends them as a list: two requests, not one per region.
- No LAU lookup: Eurostat's dissemination API has no dataset keyed by LAU code.
- No links to linked-gisco: shared ids stay strings (checklist). Each code
  already carries its string as `dcterms:identifier` in `/cl/{dim}`.
- The dataset carries a `hydra:search` template, `{id}{?dim1,…,TIME_PERIOD}`,
  one optional `hydra:IriTemplateMapping` per dimension with `hydra:property`,
  `sh:pattern` and the first observation's value as `skos:example`.
- Observations name `<{id}#ds>` instead of `<#ds>`, so a filtered view's
  observations still belong to the one dataset `/da/{id}#ds`.
- `prov:used` is the actual upstream URL, filters included.
- An upstream error passes on Eurostat's `faultstring` (e.g. "values for
  dimension are not allowed: GEO=XX999") instead of only the reason phrase.
- Tests, offline: `DataFilterTest` (syntax, encoding, rejected prefixes, value
  filters and injection), `DaTurtleTest` (a recorded filtered answer parsed
  against a filtered base: observations in `/da/{id}#ds`, every template
  example matches its own pattern, no host), `DaServletTest` (fault text).

## [2026-10-03] Bypass keys from settings.xml; Jena 6.2.0; .gitignore repaired

- The `api-keys` context-param in `web.xml` is now `${api.keys}`, filtered in
  at package time (`filteringDeploymentDescriptors`) from `~/.m2/settings.xml`;
  `pom.xml` declares it empty. No key is in the repository, as across the
  family since the shared token was rotated on 2026-08-26.
- Apache Jena 6.1.0 → 6.2.0 (`jena-arq`), the family's current release.
- `.gitignore`: the family's standard rules had been appended without a
  newline, merging the old `~` line into `~env.sh`, so `env.sh` was NOT
  ignored. Repaired, and the generated `table_of_contents.{html,rdf}` (out
  of git since 4cec05a) and a local `apache-jena-*/` distribution are now
  ignored too.
- `CLAUDE.md` added.

## [2026-10-02] CORS exposes Link, ETag, Last-Modified, Location

`CorsFilter` now sends `Access-Control-Expose-Headers: Link, ETag,
Last-Modified, Location`. Without it a browser script fetching cross-origin
could read none of them: CORS hides every header outside a short safelist.

## [2026-08-24] Loopback exempt from the rate limiter

A smoke suite is longer than one 50-request window, so a local run tripped the
limiter halfway and reported throttling as breakage. `isLoopbackRequest` now
exempts requests that genuinely originate on this machine.

Deliberately NOT by adding 127.0.0.1 to the IP exemption set: that set is tested
against the client IP, which prefers `X-Forwarded-For` — a header anybody may
send — so it would have let any request on the internet opt out of rate limiting
with one line of its own headers. The test is the connection's own peer address
being loopback AND no forwarding header being present at all. Behind the reverse
proxy every request carries one, so public traffic can never be exempted.

All notable changes to the Eurostat Linked Data Wrapper project will be documented in this file.

## [2026-07-23] Fix a literal-string User-Agent; drop the GitHub URI

- **`FeedServlet` and `CodelistsServlet` sent the literal string
  `"com.ontologycentral.estatwrap.BuildInfo.getUserAgent()"` as their
  User-Agent** — the call was quoted, so Eurostat's access log recorded a Java
  expression instead of an identifiable client. Both now call the method.
  `HttpClientUtil` was always correct.
- **`project.user.agent` and the `BuildInfo` fallback now advertise
  `https://ontologycentral.com/bot#s`** instead of the GitHub repository, so
  the URI resolves to a page with a contact address (`bot@ontologycentral.com`).

## [2026-06-30]
- Fix stale integration tests to use current SDMX 3.0 / catalogue endpoints (`CreateToCTest`, `ToCTest`, `TestEncoding`)

## [2026-06-15] CORS

- Add a permissive `CorsFilter` (allows `Accept, Content-Type, Authorization, DPoP`) so a Solid SPA can fetch resources cross-origin; an `OPTIONS` preflight is answered `204`.

## [2025-10-22]
- Refactor HTTP client code to eliminate duplication between CLI and webapp

## [2025-09-27]
- Add inventory of codelists (available at /codelists.html and /codelists.rdf)
- Add RSS/RDF feed of recent dataset updates (available at /feed.rdf)

## [2025-09-26]
- Update URI patterns: simplify fragment IDs, add rdfs:seeAlso links, and fix README.md inconsistencies
- Add SPARQL query interface endpoint (/sparql) with HTML form and Jena ARQ backend

## [2025-09-24]
- Fully support SDMX 3.0 XML API, removed legacy `/data/{id}` servlet

## [2025-09-23]
- Move towards the SDMX 3.0 XML API

## [2025-09-21]
- Major refactoring, current version of JDK and libraries

## [2018-10-30]
- Eurostat moved to https

## [2018-01-20]
- Enable caching on HTTP requests to Eurostat

## [2017-08-03]
- Removed external link to geo codelist

## [2017-06-22]
- Unicode fix, more links to dictionary files

## [2017-01-27]
- Minor fixes, project mavenised

## [2017-01-02]
- Reduced truncation

## [2016-07-14]
- Moved to updated SPARQL processing endpoint

## [2013-09-21]
- Adapted modeling closer towards [RDF Data Cube specification](http://www.w3.org/TR/vocab-data-cube/)

## [2012-09-22]
- Updated TOC, changed links to statistics, links to eurostat.linked-statistics.org (forked from here) dictionary files

## [2011-10-20]
- Remove wrongly specified geo skos concepts

## [2011-09-02]
- Restriction to 8 columns and 8192 rows

## [2011-08-25]
- Extended restriction to 8 columns (which will likely be the time dimension in most cases) and 16384 rows, and added a warning if file is truncated

## [2011-08-14]
- Corrected typo: qs:dataSet instead of qs:dataset

## [2011-07-24]
- Corrected property URIs in DSD to lowercase, added [feed with last change date](feed.rdf)

## [2011-07-21]
- Added sameAs links to [NUTS (from the EnAKTing project)](http://nuts.psi.enakting.org/) in [dic/geo](./dic/geo)

## [2011-05-26]
- Added sameAs links to [NUTS (with geometries)](http://nuts.geovocab.org/) in [dic/geo](./dic/geo)

## [2011-02-12]
- Time dimension now also with dcterms:date; minor bugfixes; added measures/dimensions list

## [2011-02-10]
- Fixed changed Eurostat URI for table of contents

## [2011-01-21]
- Added RDF Data Cube vocab data structure definitions (under /dsd/{id}), added de and fr labels to dictionary files

## [2010-12-16]
- Data adheres to the RDF Data Cube vocab; visualisations work on the new data

## [2010-09-25]
- Added [NACE](dic/nace_r2) mappings to European Union data

## [2010-09-24]
- Added restriction to 16 columns and 1024 rows due to GAE resource limitations

## [2010-09-23]
- Added ToC and [geographical](dic/geo) mappings to European Union data and UN FAO

## [2010-09-16]
- Added dataset description to [CKAN](http://www.ckan.net/package/linked-eurostat)

## [2010-08-24]
- Now dictionary files are correctly converted

## [2010-07-21]
- Updated wrapper to Eurostat's new download scheme
