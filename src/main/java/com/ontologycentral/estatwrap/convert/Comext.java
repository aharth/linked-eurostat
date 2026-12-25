package com.ontologycentral.estatwrap.convert;

import com.ontologycentral.estatwrap.DataFilter;
import com.ontologycentral.estatwrap.convert.Sdmx.Codelist;
import com.ontologycentral.estatwrap.convert.Sdmx.Dataflow;
import com.ontologycentral.estatwrap.convert.Sdmx.Dimension;
import com.ontologycentral.estatwrap.convert.Sdmx.Structure;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Eurostat Comext (EU trade in goods, {@code api/comext/dissemination}) as RDF Data Cube, in
 * Turtle, under {@code /comext/}. Laid out like the main API's routes, one level down, so that
 * the same relative references work:
 * <ul>
 *   <li>{@code comext/da/{dataset}?reporter=HU&partner=…&product=…&flow=…&freq=…&indicators=…
 *       &TIME_PERIOD=…&level=…}: observations, one per row of Comext's answer, with every code
 *       they use and every unit described in the same document. Without a query, the dataset
 *       alone ({@code #ds}) and its search template.</li>
 *   <li>{@code comext/ds/{dataset}}: the data structure ({@code #ds}), its dimension properties
 *       ({@code #dim-partner}), the measure ({@code #measure-OBS_VALUE}) and the units
 *       ({@code #unit-EUR}).</li>
 *   <li>{@code comext/cl/{codelist}}: a code list ({@code #cl}) and its codes
 *       ({@code #code-DE}), id lower-cased as in {@code /cl/}.</li>
 * </ul>
 *
 * <p>Every dimension of Comext's answer is carried under Comext's dimension id, its code as a
 * code IRI with Comext's names; the value as {@code xsd:decimal}, unchanged. The only things the
 * wrapper adds are a unit per observation, read from the {@code indicators} code, which names it
 * ({@link #UNITS}), an {@code rdfs:label} per code that ends in the code, and {@code level},
 * which keeps product codes of the given lengths and TOTAL: Eurostat cannot select by level.
 */
public final class Comext {

    /** Observations per document; the rest is cut and the cut is stated. */
    public static int MAX_OBS = 50_000;

    public static final String LICENSE = "https://creativecommons.org/licenses/by/4.0/";
    public static final String COPYRIGHT = "https://ec.europa.eu/eurostat/web/main/help/copyright-notice";
    public static final String QUDT_UNIT = "http://qudt.org/vocab/unit/";

    /** The wrapper-only parameter: product code lengths to keep. */
    public static final String LEVEL = "level";
    public static final Set<Integer> LEVELS = Set.of(2, 4, 6, 8);

    /** The dimensions a data document must select on, where the structure has them. */
    public static final String REPORTER = "reporter";
    public static final String PARTNER = "partner";
    public static final String PRODUCT = "product";
    public static final String INDICATORS = "indicators";
    /** The product code of all products, which {@code level} keeps: the whole a share is of. */
    public static final String TOTAL = "TOTAL";

    /** A unit: fragment, English label, QUDT term or null where QUDT has no honest one. */
    public record Unit(String id, String label, String qudt, String comment) {
    }

    static final Unit EUR = new Unit("EUR", "euro", QUDT_UNIT + "CCY_EUR",
            "Current euros. For years before 1999, ECU (1 ECU = 1 EUR).");
    static final Unit KEUR = new Unit("1000EUR", "thousand euro", null, "1,000 current euros.");
    static final Unit KG100 = new Unit("100KG", "100 kg", null,
            "Hundreds of kilograms (net mass): QUDT has no unit of 100 kg.");
    static final Unit KG = new Unit("KG", "kilogram", QUDT_UNIT + "KiloGM", "Net mass.");
    static final Unit TONNE = new Unit("TONNE", "tonne", QUDT_UNIT + "TONNE", "Net mass.");
    static final Unit SUPPL = new Unit("SUPPL", "supplementary unit", null,
            "The supplementary unit of the product's CN8 code (items, litres, pairs, …),"
                    + " which varies by product and which this dataset does not give.");

    /**
     * The unit each {@code indicators} code names (CXT_INDICATORS 50.0, read 2026-12-11). Keyed
     * on the code because the code is the unit's only statement in Comext: a value of
     * {@code VALUE_IN_EUROS} is in euros. A code not listed gets no unit, and says so.
     */
    public static final Map<String, Unit> UNITS = Map.ofEntries(
            Map.entry("VALUE_IN_EUROS", EUR), Map.entry("VALUE_IN_EUR", EUR), Map.entry("VALUE_EUR", EUR),
            Map.entry("VALUE_1000EURO", KEUR),
            Map.entry("QUANTITY_IN_100KG", KG100), Map.entry("QUANTITY_100KG", KG100),
            Map.entry("QUANTITY_IN_KG", KG), Map.entry("QUANTITY_KG", KG),
            Map.entry("QUANTITY_IN_TONS", TONNE), Map.entry("QUANTITY_TONS", TONNE),
            Map.entry("QUANTITY_TON", TONNE),
            Map.entry("SUPPLEMENTARY_QUANTITY", SUPPL), Map.entry("SUPPL_QUANTITY", SUPPL),
            Map.entry("SUP_QUANTITY", SUPPL), Map.entry("QUANTITY_IN_SUPPL_UNIT", SUPPL));

    private static final Pattern YEAR = Pattern.compile("[0-9]{4}");
    private static final Pattern MONTH = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");
    private static final Pattern DECIMAL = Pattern.compile("[+-]?([0-9]+\\.?[0-9]*|\\.[0-9]+)");
    private static final Pattern LANG = Pattern.compile("[A-Za-z]{1,8}(-[A-Za-z0-9]{1,8})*");

    private Comext() {
    }

    // ---- names

    /** The path segment of a code list: lower case, as {@code /cl/} mints it. */
    public static String clSegment(String codelistId) {
        return codelistId.toLowerCase(Locale.ROOT);
    }

    /** Letters, digits and {@code -._~} as they are, every other byte percent-encoded. */
    static String fragment(String s) {
        StringBuilder sb = new StringBuilder();
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if (c < 0x80 && (Character.isLetterOrDigit(c) || "-._~".indexOf(c) >= 0)) {
                sb.append((char) c);
            } else {
                sb.append('%').append(String.format("%02X", c));
            }
        }
        return sb.toString();
    }

    static String code(Dimension d, String code) {
        return "../cl/" + fragment(clSegment(d.codelistId())) + "#code-" + fragment(code);
    }

    static String esc(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    static String lit(String s) {
        return "\"" + esc(s) + "\"";
    }

    static String lit(String s, String lang) {
        return lang != null && LANG.matcher(lang).matches() ? lit(s) + "@" + lang : lit(s);
    }

    /** Eurostat's timestamp as xsd:dateTime: it writes the zone as +0100, XSD has +01:00. */
    static String timestamp(String s) {
        String t = s.replaceFirst("([+-][0-9]{2})([0-9]{2})$", "$1:$2");
        return t.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9:.]+(Z|[+-][0-9]{2}:[0-9]{2})?")
                ? lit(t) + "^^xsd:dateTime" : lit(s);
    }

    static String time(Instant t) {
        return lit(t.truncatedTo(ChronoUnit.SECONDS).toString()) + "^^xsd:dateTime";
    }

    // ---- shared parts

    static void prefixes(Writer w, String dataset) throws IOException {
        w.write("@prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .\n");
        w.write("@prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .\n");
        w.write("@prefix xsd: <http://www.w3.org/2001/XMLSchema#> .\n");
        w.write("@prefix owl: <http://www.w3.org/2002/07/owl#> .\n");
        w.write("@prefix foaf: <http://xmlns.com/foaf/0.1/> .\n");
        w.write("@prefix qb: <http://purl.org/linked-data/cube#> .\n");
        w.write("@prefix sdmx-attribute: <http://purl.org/linked-data/sdmx/2009/attribute#> .\n");
        w.write("@prefix dcterms: <http://purl.org/dc/terms/> .\n");
        w.write("@prefix prov: <http://www.w3.org/ns/prov#> .\n");
        w.write("@prefix hydra: <http://www.w3.org/ns/hydra/core#> .\n");
        w.write("@prefix sh: <http://www.w3.org/ns/shacl#> .\n");
        w.write("@prefix skos: <http://www.w3.org/2004/02/skos/core#> .\n");
        if (dataset != null) {
            w.write("@prefix dim: <../ds/" + fragment(dataset) + "#> .\n");
        }
        w.write("\n");
    }

    /** Licence, credit, provenance of the document {@code <>}, made from {@code upstream}. */
    static void document(Writer w, String label, String credit, String upstream, Instant now)
            throws IOException {
        w.write("<>\n");
        w.write("    rdfs:label " + lit(label, "en") + " ;\n");
        w.write("    rdfs:comment \"No guarantee of correctness! USE AT YOUR OWN RISK!\" ;\n");
        w.write("    dcterms:publisher \"Eurostat (https://ec.europa.eu/eurostat) via Linked Eurostat\" ;\n");
        w.write("    dcterms:license <" + LICENSE + "> ;\n");
        w.write("    dcterms:rights " + lit(credit, "en") + " ;\n");
        w.write("    rdfs:seeAlso <" + COPYRIGHT + "> ;\n");
        w.write("    prov:hadPrimarySource <" + upstream + "> ;\n");
        w.write("    prov:generatedAtTime " + time(now) + " ;\n");
        w.write("    prov:wasAttributedTo <../../index#estatwrap> ;\n");
        w.write("    prov:wasGeneratedBy <#transformation> .\n\n");
        w.write("<#transformation>\n");
        w.write("    a prov:Activity ;\n");
        w.write("    rdfs:label \"Comext SDMX to RDF transformation\" ;\n");
        w.write("    prov:used <" + upstream + "> ;\n");
        w.write("    prov:wasAssociatedWith <../../index#estatwrap> ;\n");
        w.write("    prov:endedAtTime " + time(now) + " .\n\n");
        w.write("<../../index#estatwrap>\n");
        w.write("    a prov:SoftwareAgent ;\n");
        w.write("    rdfs:label \"Linked Eurostat (estatwrap)\" ;\n");
        w.write("    foaf:homepage <../../> ;\n");
        w.write("    dcterms:description \"Service for converting Eurostat SDMX data to RDF\" .\n\n");
    }

    /** The credit Eurostat's reuse policy asks for, and what was done to the data. */
    static String credit(String what) {
        return "Source: Eurostat, Comext, " + what + ". © European Union, 1995-today; reused under"
                + " Eurostat's copyright notice (CC BY 4.0). Converted to RDF by Linked Eurostat:"
                + " Comext's codes, names and values unchanged; not a service of Eurostat.";
    }

    static String flowName(Dataflow f) {
        return f.names().getOrDefault("en", f.id());
    }

    /** The dataset {@code <{id}#ds>}, as every data document names it. */
    static void dataset(Writer w, Dataflow f) throws IOException {
        String ds = fragment(f.id());
        w.write("<" + ds + "#ds>\n");
        w.write("    a qb:DataSet ;\n");
        w.write("    dcterms:identifier " + lit(f.id()) + " ;\n");
        for (Map.Entry<String, String> e : f.names().entrySet()) {
            w.write("    rdfs:label " + lit(e.getValue(), e.getKey()) + " ;\n");
        }
        if (f.updated() != null) {
            w.write("    dcterms:modified " + timestamp(f.updated()) + " ;\n");
        }
        w.write("    rdfs:comment \"Comext's dataset as the API serves it now: EU trade by the"
                + " community concept, values in current euros. Eurostat revises past periods;"
                + " earlier releases are not kept here.\"@en ;\n");
        w.write("    qb:structure <../ds/" + ds + "#ds> .\n\n");
    }

    static void unit(Writer w, Unit u, String prefix) throws IOException {
        w.write(prefix + "unit-" + u.id() + ">\n");
        w.write("    a skos:Concept ;\n");
        w.write("    skos:notation " + lit(u.id()) + " ;\n");
        w.write("    rdfs:label " + lit(u.label(), "en") + " ;\n");
        if (u.qudt() != null) {
            w.write("    skos:exactMatch <" + u.qudt() + "> ;\n");
        }
        w.write("    rdfs:comment " + lit(u.comment(), "en") + " .\n\n");
    }

    /** A code: notation, Comext's names, and a label "{English name} ({code})". */
    static void code(Writer w, String iri, String scheme, String code, Map<String, String> names,
            String missing) throws IOException {
        w.write("<" + iri + ">\n");
        w.write("    a skos:Concept ;\n");
        w.write("    skos:inScheme <" + scheme + "> ;\n");
        w.write("    skos:notation " + lit(code));
        if (names == null) {
            w.write(" ;\n    rdfs:label " + lit(code) + " ;\n");
            w.write("    rdfs:comment " + lit(missing, "en") + " .\n\n");
            return;
        }
        String en = names.get("en");
        if (en != null) {
            w.write(" ;\n    rdfs:label " + lit(en + " (" + code + ")", "en"));
        }
        for (Map.Entry<String, String> e : names.entrySet()) {
            w.write(" ;\n    skos:prefLabel " + lit(e.getValue(), e.getKey()));
        }
        w.write(" .\n\n");
    }

    // ---- comext/da/{dataset}: the search template

    static void template(Writer w, Structure s, String dataset, Map<String, String> examples)
            throws IOException {
        List<String> vars = new ArrayList<>();
        for (Dimension d : s.dimensions()) {
            vars.add(d.id());
        }
        if (s.dimension(PRODUCT) != null) {
            vars.add(LEVEL);
        }
        w.write("<" + fragment(dataset) + "#ds> hydra:search [\n");
        w.write("    a hydra:IriTemplate ;\n");
        w.write("    hydra:template " + lit(dataset + "{?" + String.join(",", vars) + "}") + " ;\n");
        w.write("    hydra:variableRepresentation hydra:BasicRepresentation ;\n");
        w.write("    rdfs:comment " + lit("Observations of one reporter, selected by Comext's codes,"
                + " matched exactly by Eurostat; a comma separates several codes. reporter is"
                + " required, and partner or product. TIME_PERIOD takes years (2023) or months"
                + " (2023-01), with ge:/le: for a range (ge:2020+le:2023). level keeps product"
                + " codes of 2 (HS chapter), 4 (HS heading), 6 (HS subheading) or 8 (CN8)"
                + " characters, with Comext's confidential codes of that length (01XX), and TOTAL,"
                + " the whole a share is of; Eurostat cannot select by level, so the wrapper drops"
                + " the other rows.", "en") + " ;\n");
        for (String v : vars) {
            boolean time = v.equals(DataFilter.TIME);
            boolean level = v.equals(LEVEL);
            w.write("    hydra:mapping [\n");
            w.write("        a hydra:IriTemplateMapping ;\n");
            w.write("        hydra:variable " + lit(v) + " ;\n");
            w.write("        hydra:required " + (v.equals(REPORTER) ? "true" : "false") + " ;\n");
            if (!level) {
                w.write("        hydra:property dim:dim-" + fragment(v) + " ;\n");
            }
            w.write("        sh:pattern " + lit(level ? "^[2468](,[2468])*$"
                    : time ? DataFilter.TIME_PATTERN : DataFilter.CODE_PATTERN));
            String ex = examples.get(v);
            if (ex != null) {
                w.write(" ;\n        skos:example " + lit(ex));
            }
            w.write("\n    ] ;\n");
        }
        w.write("    hydra:operation [\n");
        w.write("        a hydra:Operation ;\n");
        w.write("        hydra:method \"GET\" ;\n");
        w.write("        hydra:returns qb:Observation ;\n");
        w.write("        hydra:possibleStatus [ hydra:statusCode 200 ], [ hydra:statusCode 400 ],"
                + " [ hydra:statusCode 502 ]\n");
        w.write("    ]\n");
        w.write("] .\n\n");
    }

    /** Examples for DS-045409 that select Hungary's 2023 trade by HS heading. */
    static final Map<String, String> EXAMPLES = Map.of("freq", "A", REPORTER, "HU", PARTNER, "WORLD",
            PRODUCT, "8703", "flow", "2", INDICATORS, "VALUE_IN_EUROS", DataFilter.TIME, "2023",
            LEVEL, "4");

    /** {@code comext/da/{dataset}} without a query: the dataset and its template. */
    public static void writeDataset(Writer w, Dataflow f, Structure s, String upstream, Instant now)
            throws IOException {
        prefixes(w, f.id());
        document(w, f.id() + " (" + flowName(f) + ")", credit(f.id() + " (" + flowName(f) + ")"),
                upstream, now);
        w.write("<> foaf:primaryTopic <" + fragment(f.id()) + "#ds> .\n\n");
        dataset(w, f);
        template(w, s, f.id(), EXAMPLES);
        w.flush();
    }

    // ---- comext/da/{dataset}?…: observations

    /** Reads SDMX-CSV 2.0 ({@code format=csvdata}): the column positions of a header. */
    public record Columns(int value, int[] dims) {
    }

    /**
     * The positions of {@code OBS_VALUE} and of each dimension, in the structure's order.
     *
     * @throws IOException naming every column the structure has and the header lacks
     */
    public static Columns columns(String header, Structure s) throws IOException {
        if (header == null) {
            throw new IOException("Comext's answer is empty, not even a header");
        }
        List<String> cols = split(header);
        List<String> missing = new ArrayList<>();
        int[] dims = new int[s.dimensions().size()];
        for (int i = 0; i < dims.length; i++) {
            dims[i] = cols.indexOf(s.dimensions().get(i).id());
            if (dims[i] < 0) {
                missing.add(s.dimensions().get(i).id());
            }
        }
        int value = cols.indexOf("OBS_VALUE");
        if (value < 0) {
            missing.add("OBS_VALUE");
        }
        if (!missing.isEmpty()) {
            throw new IOException("Comext's CSV header lacks " + String.join(", ", missing) + ": " + header);
        }
        return new Columns(value, dims);
    }

    /** One CSV line: comma-separated, a field in double quotes may hold commas and "" for ". */
    static List<String> split(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    sb.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    sb.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                out.add(sb.toString());
                sb.setLength(0);
            } else {
                sb.append(c);
            }
        }
        out.add(sb.toString());
        return out;
    }

    /**
     * Observations from Comext's SDMX-CSV answer.
     *
     * @param label the document's label ("DS-045409 …: HU")
     * @param codelists a coded dimension's code list, by id; loaded before anything is written
     * @param levels product code lengths to keep, or empty for all
     * @return the number of observations written
     * @throws IOException for a header that lacks a column (before anything is written)
     */
    public static int writeData(Writer w, Dataflow f, Structure s, Map<String, Codelist> codelists,
            BufferedReader csv, String upstream, Set<Integer> levels, String selection, Instant now)
            throws IOException {
        Columns c = columns(csv.readLine(), s);
        List<Dimension> dims = s.dimensions();
        int productAt = -1;
        for (int i = 0; i < dims.size(); i++) {
            if (dims.get(i).id().equals(PRODUCT)) {
                productAt = i;
            }
        }
        int indicatorsAt = -1;
        for (int i = 0; i < dims.size(); i++) {
            if (dims.get(i).id().equals(INDICATORS)) {
                indicatorsAt = i;
            }
        }

        prefixes(w, f.id());
        document(w, f.id() + " (" + flowName(f) + "): " + selection,
                credit(f.id() + " (" + flowName(f) + ")"), upstream, now);
        w.write("<> foaf:topic <" + fragment(f.id()) + "#ds> ;\n");
        w.write("    dcterms:isPartOf <" + fragment(f.id()) + "> ;\n");
        w.write("    rdfs:comment " + lit("The observations whose codes are among those the query"
                + " names" + (levels.isEmpty() ? "" : ", and whose product code has "
                + joinInts(levels) + " characters, or is TOTAL (level; the other levels were"
                + " dropped by the wrapper)") + ". Comext uses the EU community concept"
                + " (goods entering or leaving the EU through this member state), not the national"
                + " concept, so its totals differ from national statistics.", "en") + " .\n\n");
        dataset(w, f);

        // codes and units used, described after the observations
        List<Set<String>> used = new ArrayList<>();
        for (int i = 0; i < dims.size(); i++) {
            used.add(new LinkedHashSet<>());
        }
        Set<Unit> units = new LinkedHashSet<>();
        Set<String> unitless = new TreeSet<>();
        int n = 0;
        int dropped = 0;
        int noValue = 0;
        boolean truncated = false;
        String line;
        while ((line = csv.readLine()) != null) {
            if (line.isEmpty()) {
                continue;
            }
            List<String> row = split(line);
            String[] key = new String[dims.size()];
            for (int i = 0; i < key.length; i++) {
                if (c.dims()[i] >= row.size()) {
                    throw new IOException("short row in Comext's answer: " + line);
                }
                key[i] = row.get(c.dims()[i]);
            }
            if (productAt >= 0 && !levels.isEmpty() && !levels.contains(key[productAt].length())
                    && !key[productAt].equals(TOTAL)) {
                dropped++;
                continue;
            }
            if (n >= MAX_OBS) {
                truncated = true;
                break;
            }
            n++;
            w.write("<#o-" + fragment(String.join(".", key)) + ">\n");
            w.write("    a qb:Observation ;\n");
            w.write("    qb:dataSet <" + fragment(f.id()) + "#ds> ;\n");
            String period = null;
            for (int i = 0; i < key.length; i++) {
                Dimension d = dims.get(i);
                w.write("    dim:dim-" + fragment(d.id()) + " ");
                if (d.coded()) {
                    used.get(i).add(key[i]);
                    w.write("<" + code(d, key[i]) + "> ;\n");
                } else if (d.time() && YEAR.matcher(key[i]).matches()) {
                    period = key[i];
                    w.write(lit(key[i]) + "^^xsd:gYear ;\n");
                } else if (d.time() && MONTH.matcher(key[i]).matches()) {
                    period = key[i];
                    w.write(lit(key[i]) + "^^xsd:gYearMonth ;\n");
                } else {
                    w.write(lit(key[i]) + " ;\n");
                }
            }
            if (indicatorsAt >= 0) {
                Unit u = UNITS.get(key[indicatorsAt]);
                if (u != null) {
                    units.add(u);
                    w.write("    sdmx-attribute:unitMeasure dim:unit-" + u.id() + " ;\n");
                } else {
                    unitless.add(key[indicatorsAt]);
                }
            }
            String v = row.size() > c.value() ? row.get(c.value()).strip() : "";
            if (DECIMAL.matcher(v).matches()) {
                w.write("    dim:measure-OBS_VALUE " + lit(v) + "^^xsd:decimal .\n\n");
            } else {
                noValue++;
                w.write("    rdfs:comment " + lit(v.isEmpty() ? "Comext gives no value."
                        : "Comext gives no number but: " + v, "en") + " .\n\n");
            }
        }

        for (int i = 0; i < dims.size(); i++) {
            Dimension d = dims.get(i);
            if (!d.coded()) {
                continue;
            }
            Codelist cl = codelists.get(d.codelistId());
            String scheme = "../cl/" + fragment(clSegment(d.codelistId())) + "#cl";
            for (String k : used.get(i)) {
                Map<String, String> names = cl == null ? null : cl.codes().get(k);
                code(w, code(d, k), scheme, k, names, "Not in Comext's code list " + d.codelistId()
                        + " " + d.codelistVersion() + ".");
            }
        }
        for (Unit u : units) {
            unit(w, u, "<../ds/" + fragment(f.id()) + "#");
        }
        if (!unitless.isEmpty()) {
            w.write("<#transformation> rdfs:comment " + lit("No unit is given for indicators "
                    + String.join(", ", unitless) + ": their code names none the wrapper knows.", "en")
                    + " .\n");
        }
        w.write("<#transformation> rdfs:comment " + lit(n + " observations"
                + (noValue > 0 ? ", " + noValue + " of them without a value" : "")
                + (dropped > 0 ? "; " + dropped + " rows of other product levels dropped" : "")
                + ".", "en") + " .\n");
        if (truncated) {
            w.write("<#transformation> rdfs:comment " + lit("Incomplete: stopped after " + MAX_OBS
                    + " observations. Select fewer partners, products, levels or periods.", "en")
                    + " .\n");
        }
        w.flush();
        return n;
    }

    private static String joinInts(Set<Integer> s) {
        List<String> out = new ArrayList<>();
        for (Integer i : new TreeSet<>(s)) {
            out.add(Integer.toString(i));
        }
        return String.join(" or ", out);
    }

    // ---- comext/ds/{dataset}

    public static void writeStructure(Writer w, Dataflow f, Structure s, String upstream, Instant now)
            throws IOException {
        prefixes(w, null);
        document(w, "Data structure of " + f.id() + " (" + flowName(f) + ")",
                credit("data structure " + s.id() + " " + s.version()), upstream, now);
        String self = fragment(f.id());
        w.write("<> foaf:primaryTopic <" + self + "#ds> ;\n");
        w.write("    rdfs:seeAlso <../da/" + self + "> .\n\n");
        w.write("<" + self + "#ds>\n");
        w.write("    a qb:DataStructureDefinition ;\n");
        w.write("    dcterms:identifier " + lit(s.id()) + " ;\n");
        w.write("    owl:versionInfo " + lit(s.version() == null ? "" : s.version()));
        int order = 1;
        for (Dimension d : s.dimensions()) {
            w.write(" ;\n    qb:component [ qb:dimension <" + self + "#dim-" + fragment(d.id())
                    + "> ; qb:order " + order++ + " ]");
        }
        for (String m : s.measures()) {
            w.write(" ;\n    qb:component [ qb:measure <" + self + "#measure-" + fragment(m) + "> ]");
        }
        if (s.dimension(INDICATORS) != null) {
            w.write(" ;\n    qb:component [ qb:attribute sdmx-attribute:unitMeasure ;"
                    + " qb:componentAttachment qb:Observation ]");
        }
        w.write(" .\n\n");
        for (Dimension d : s.dimensions()) {
            w.write("<" + self + "#dim-" + fragment(d.id()) + ">\n");
            w.write("    a qb:DimensionProperty" + (d.coded() ? ", qb:CodedProperty" : "") + " ;\n");
            w.write("    dcterms:identifier " + lit(d.id()) + " ;\n");
            w.write("    rdfs:label " + lit(d.id()));
            // the shared dimensions that /index names; partner is not the area the figure is about
            if (d.id().equals(REPORTER) || d.time()) {
                w.write(" ;\n    rdfs:subPropertyOf <http://purl.org/linked-data/sdmx/2009/dimension#"
                        + (d.time() ? "refPeriod" : "refArea") + ">");
            }
            if (d.coded()) {
                w.write(" ;\n    qb:codeList <../cl/" + fragment(clSegment(d.codelistId())) + "#cl> ;\n");
                w.write("    rdfs:range skos:Concept");
            }
            if (d.id().equals(INDICATORS)) {
                w.write(" ;\n    rdfs:comment " + lit("What OBS_VALUE measures; it also names the"
                        + " unit, which each observation gives as sdmx-attribute:unitMeasure.", "en"));
            }
            if (d.time()) {
                w.write(" ;\n    rdfs:comment " + lit("The reference period: xsd:gYear for a year,"
                        + " xsd:gYearMonth for a month, else Comext's string.", "en"));
            }
            w.write(" .\n\n");
        }
        for (String m : s.measures()) {
            w.write("<" + self + "#measure-" + fragment(m) + ">\n");
            w.write("    a qb:MeasureProperty ;\n");
            w.write("    dcterms:identifier " + lit(m) + " ;\n");
            w.write("    rdfs:label " + lit(m) + " ;\n");
            w.write("    rdfs:range xsd:decimal .\n\n");
        }
        if (s.dimension(INDICATORS) != null) {
            for (Unit u : new LinkedHashSet<>(UNITS.values())) {
                unit(w, u, "<" + self + "#");
            }
        }
        w.flush();
    }

    // ---- comext/cl/{codelist}

    public static void writeCodelist(Writer w, Codelist cl, String upstream, Instant now) throws IOException {
        prefixes(w, null);
        document(w, "Comext code list " + cl.id(), credit("code list " + cl.id() + " " + cl.version()),
                upstream, now);
        String self = fragment(clSegment(cl.id()));
        w.write("<> foaf:primaryTopic <" + self + "#cl> .\n\n");
        w.write("<" + self + "#cl>\n");
        w.write("    a skos:ConceptScheme ;\n");
        w.write("    skos:notation " + lit(cl.id()) + " ;\n");
        for (Map.Entry<String, String> e : cl.names().entrySet()) {
            w.write("    skos:prefLabel " + lit(e.getValue(), e.getKey()) + " ;\n");
        }
        w.write("    owl:versionInfo " + lit(cl.version() == null ? "" : cl.version()) + " .\n\n");
        for (Map.Entry<String, Map<String, String>> e : cl.codes().entrySet()) {
            code(w, self + "#code-" + fragment(e.getKey()), self + "#cl", e.getKey(), e.getValue(), null);
        }
        w.flush();
    }
}
