# URI Templates and Patterns

This document defines the URI structure and patterns used by the Linked Eurostat application.

## Parameter Definitions

- `{id}` - Dataset identifier (e.g., `tag00038`, `tec00114`)
- `{dim}` - Dimension name (e.g., `geo`, `time`, `freq`) - lowercase version of component ID

## Upstream Eurostat API Structure

The application maps to Eurostat's API which has three main branches:

```
https://ec.europa.eu/eurostat/api/dissemination/
├── sdmx/3.0/
│   ├── data/dataflow/ESTAT/{id}/1.0              # Actual statistical data
│   └── structure/
│       ├── dataflow/ESTAT/{id}                   # Dataflow metadata
│       ├── datastructure/ESTAT/{id}              # Data structure definitions
│       ├── codelist/ESTAT/{dim}                  # Code lists
│       ├── conceptscheme/ESTAT/{id}              # Concept schemes
│       └── dataconstraint/ESTAT/{id}             # Data constraints
├── catalogue/
│   ├── toc/xml                                   # Table of contents (dataset catalog)
│   └── rss/en/statistics-update.rss              # RSS feed of dataset updates
└── files/
    └── inventory?type=codelist                   # Codelist inventory
```

## URI Structure Documents

**Document URIs** (without fragments) refer to entire RDF documents.

### Endpoints

- `/cl/{dim}` - Code Lists (SKOS Concept Schemes and Concepts)
  - → `/sdmx/3.0/structure/codelist/ESTAT/{dim}`
  - RDF/XML, or Turtle when `Accept` ranks `text/turtle` above `application/rdf+xml`
- `/cs/{id}` - Concept Schemes
  - → `/sdmx/3.0/structure/conceptscheme/ESTAT/{id}`
- `/ds/{id}` - Data Structure Definitions, with the codes the dataset uses (`sh:in` per filter,
  named) as far as they fit; from the data constraint and the dataflow's reduced code lists
  - → `/sdmx/3.0/structure/datastructure/ESTAT/{id}`
  - RDF/XML, or Turtle when `Accept` ranks `text/turtle` above `application/rdf+xml`
- `/df/{id}` - Data Flows
  - → `/sdmx/3.0/structure/dataflow/ESTAT/{id}`
- `/dc/{id}` - Data Constraints
  - → `/sdmx/3.0/structure/dataconstraint/ESTAT/{id}`
- `/da/{id}` - Data Observations
  - → `/sdmx/3.0/data/dataflow/ESTAT/{id}/1.0?format=tsv&compress=false`
- `/da/{id}{?dim,…}` - Data Observations filtered by dimension codes, e.g.
  `/da/demo_r_pjanaggr3?geo=DE254,DE255&TIME_PERIOD=ge:2022`
  - → the same, plus `&c[{dim}]={value}` per parameter (percent-encoded)
  - Codes match exactly; a comma lists alternatives. `TIME_PERIOD` also takes
    `ge:`, `gt:`, `le:`, `lt:`, and `+` for a range (`ge:2015+le:2020`).
  - No prefixes, no filter on values: Eurostat answers 400 to both.
  - Advertised in each `/da/{id}` document as `<{id}#ds> hydra:search`, and in `/ds/{id}`.
  - `#measure-OBS_VALUE` is an `xsd:decimal`, absent where Eurostat has `:`. Flags are apart:
    `#attr-OBS_FLAG` (`/cl/obs_flag#code-p`), `#attr-CONF_STATUS` (`/cl/conf_status#code-C`).
    The flags b, e, f, i and p are also `sdmx-attribute:obsStatus` with SDMX's code, one triple each.
- `/toc.html` / `/toc.rdf` - Table of Contents (Datasets Catalog)
  - → `/catalogue/toc/xml`
- `/codelists.html` / `/codelists.rdf` - Codelists Inventory (SKOS Concept Schemes Catalog)
  - → `/files/inventory?type=codelist`
- `/feed.rdf` - RSS/RDF Feed of Recent Dataset Update Events
  - → `/catalogue/rss/en/statistics-update.rss`
- `/index`, `/index.ttl`, `/index.rdf` - Where a client starts: the wrapper
  (`#estatwrap`), the catalog (`#catalog`), its datasets (`#eurostat`, `#comext`) and
  their `hydra:search` templates. Never calls upstream. `/index` negotiates, Turtle by
  default. `/` redirects there (303) when `Accept` prefers RDF to HTML.
- `/search{?q,offset,count}` - Datasets by the words of their title (en, fr, de) or their code,
  as Turtle, shortest titles first: the answer is an `as:OrderedCollection` whose
  `as:orderedItems` is an `rdf:List` of the hits (`ds/{id}#ds`, with `rdfs:label` and
  `void:inDataset` `da/{id}#ds`), beside a paged `hydra:Collection` of the datasets at `#members`. Described on `index#catalog`. Answers from the
  table of contents read at startup; never calls upstream. 400 for a missing `q` or a
  parameter it does not know, 503 when the table of contents is not loaded.
- `/routes`, `/routes.json`, `/routes.ttl` - Every route with its path, media types and
  parameters, read from the servlet mappings. Never calls upstream. JSON by default.
- `/status`, `/status.json` - What the wrapper has seen of Eurostat per kind of
  call (`data`, `structure`, `catalogue`, `self`) and the TOC; never calls
  upstream. 200 when data is servable, else 503.

## URI Structure Fragments

**Fragment Identifiers** (with `#`) refer to specific resources within documents and are used in property values.

### Additional Parameter Definitions

- `{clid}` - Codelist identifier (e.g., `CL_GEO`, `CL_TIME`, `CL_FREQ`) - component ID with "CL_" prefix
- `{compid}` - Component identifier (e.g., `FREQ`, `GEO`, `OBS_FLAG`, `OBS_VALUE`) - raw SDMX component ID
- `{value}` - Code or concept value (e.g., `EU27`, `AT`, `2020`, `A` for annual frequency)

**Parameter Relationships:** For a geographic dimension:
- Component ID: `GEO` → used in `#component-GEO`, `#dim-GEO`
- Codelist ID: `CL_GEO` → used in `#cl-CL_GEO`, codelist references
- Dimension name: `geo` → used in `/cl/geo` URL path

### Main Resources
- `/cs/{id}#cs` - The concept scheme resource
- `/ds/{id}#ds` - The data structure definition resource
- `/df/{id}#df` - The dataflow resource
- `/dc/{id}#constraint` - The data constraint resource
- `/cl/{dim}#cl-{clid}` - The codelist scheme resource
- `/da/{id}#ds` - The data set resource
- `/feed.rdf#update-{id}-{timestamp}` - Dataset update event activities

### Sub-Resources
- `/cl/{dim}#code-{value}` - Individual code resources (e.g., `#code-EU27`)
- `/cs/{id}#concept-{value}` - Individual concepts (e.g., `#concept-2020`)
- `/ds/{id}#component-{compid}` - Data structure components (e.g., `#component-FREQ`)
- `/ds/{id}#dim-{compid}` - Dimension properties (e.g., `#dim-GEO`)
- `/ds/{id}#attr-{compid}` - Attribute properties (e.g., `#attr-OBS_FLAG`)
- `/ds/{id}#measure-{compid}` - Measure properties (e.g., `#measure-OBS_VALUE`)

## Semantic Model

The application uses well-known vocabularies to describe the resources, including the W3C Data Cube vocabulary (qb:), SKOS vocabulary (skos:), and DCAT vocabulary (dcat:).

### Document URI Classes

Document URIs (without fragments) are not assigned explicit RDF classes. They are described with properties like `rdfs:comment`, `dcterms:publisher`, and `foaf:topic` pointing to the main fragment resource.

### Fragment URI Classes

#### Main Resources
- `/cs/{id}#cs` → `skos:ConceptScheme`
- `/ds/{id}#ds` → `qb:DataStructureDefinition`
- `/df/{id}#df` → `dcat:Dataset`
- `/dc/{id}#dc` → no class (Data Cube has none for a constraint); `dcterms:type` gives its SDMX role
- `/cl/{dim}#cl-{clid}` → `skos:ConceptScheme`
- `/da/{id}#ds` → `qb:DataSet`
- `/feed.rdf#update-{id}-{timestamp}` → `prov:Activity`

#### Sub-Resources
- `/cl/{dim}#code-{value}` → `skos:Concept`
- `/cs/{id}#concept-{value}` → `skos:Concept`
- `/ds/{id}#component-{compid}` → `qb:ComponentSpecification`
- `/ds/{id}#dim-{compid}` → `qb:DimensionProperty`
- `/ds/{id}#attr-{compid}` → `qb:AttributeProperty`
- `/ds/{id}#measure-{compid}` → `qb:MeasureProperty`


## Comext (EU trade in goods)

Eurostat's Comext database has its own SDMX 3.0 API
(`https://ec.europa.eu/eurostat/api/comext/dissemination/sdmx/3.0`). It is served
under `/comext/`, with the same layout one level down, so the relative references
(`../ds/{id}#dim-…`, `../cl/{clid}#code-…`) work the same way.

- `/comext/da/{dataset}` → the dataset (`#ds`, `qb:DataSet`) and its `hydra:search`
  template; no observations.
- `/comext/da/{dataset}?reporter={code}&partner=…&product=…&flow=…&freq=…&indicators=…&TIME_PERIOD=…&level=…`
  → `qb:Observation`s (`#o-{key}`), one per row of Comext's answer. `reporter` (one
  code) is required, and `partner` or `product`. Codes are Comext's, matched exactly by
  Eurostat; a comma separates several. `level` (2, 4, 6, 8) keeps product codes of
  that length, and `TOTAL`; the wrapper does this, as Eurostat cannot. Every code used
  and every unit is described in the same document. At most 50,000 observations; a
  cut is stated.
- `/comext/ds/{dataset}` → `#ds` (`qb:DataStructureDefinition`), `#dim-{dim}`
  (`qb:DimensionProperty`), `#measure-OBS_VALUE`, `#unit-{unit}` (`skos:Concept`;
  `#unit-EUR` `skos:exactMatch` QUDT `unit:CCY_EUR`).
- `/comext/cl/{clid}` (lower case) → `#cl` (`skos:ConceptScheme`), `#code-{code}`
  (`skos:Concept`, `skos:notation`, Comext's names as `skos:prefLabel`, and
  `rdfs:label` "{English name} ({code})").

Example, Hungary's 2023 trade by HS heading, in euros, with the world total:

```
/comext/da/DS-045409?reporter=HU&partner=WORLD&flow=1,2&freq=A&indicators=VALUE_IN_EUROS&TIME_PERIOD=2023&level=4
```

Flow `1` is imports, `2` exports. Comext uses the EU community concept, not the
national one.

## Design Principles

- **Relative paths:** All cross-references use `../` relative paths
- **Case preservation:** Fragment identifiers preserve original case
- **Semantic prefixing:** Clear prefixes identify resource types
- **Consistency:** Uniform patterns across all endpoints

