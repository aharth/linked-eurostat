package com.ontologycentral.estatwrap.convert;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.ontologycentral.estatwrap.convert.Sdmx.Codelist;
import com.ontologycentral.estatwrap.convert.Sdmx.Dataflow;
import com.ontologycentral.estatwrap.convert.Sdmx.Dimension;
import com.ontologycentral.estatwrap.convert.Sdmx.Structure;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.jena.query.QueryExecutionFactory;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.rdf.model.Literal;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.junit.Test;

/**
 * {@code /comext/…} from Comext's answers for Hungary, 2023 (recorded 2026-12-11 under
 * {@code src/test/resources/comext/}; the two big code lists trimmed to the codes used). No network.
 */
public class ComextTest {

    static final String ROOT = "https://estatwrap.example/comext/";
    static final String DOC = ROOT + "da/DS-045409?reporter=HU&partner=WORLD,DE&freq=A&TIME_PERIOD=2023";
    static final String UPSTREAM = "https://ec.europa.eu/eurostat/api/comext/dissemination/sdmx/3.0/data/"
            + "dataflow/ESTAT/DS-045409/1.0?format=csvdata&compress=false";
    static final String QB = "http://purl.org/linked-data/cube#";
    static final String SKOS = "http://www.w3.org/2004/02/skos/core#";
    static final String DIM = ROOT + "ds/DS-045409#";
    static final Instant NOW = Instant.parse("2026-12-11T12:00:00Z");

    static InputStream res(String name) {
        InputStream in = ComextTest.class.getResourceAsStream("/comext/" + name);
        assertNotNull(name, in);
        return in;
    }

    static Dataflow flow() throws IOException {
        return Sdmx.dataflow(res("dataflow-DS-045409.xml"));
    }

    static Structure structure() throws IOException {
        return Sdmx.structure(res("datastructure-DS-045409.xml"));
    }

    static Map<String, Codelist> codelists(Structure s) throws IOException {
        Map<String, Codelist> m = new HashMap<>();
        for (Dimension d : s.dimensions()) {
            if (d.coded()) {
                m.put(d.codelistId(), Sdmx.codelist(res("codelist-" + d.codelistId() + ".xml")));
            }
        }
        return m;
    }

    static String data(Set<Integer> levels) throws IOException {
        Structure s = structure();
        StringWriter w = new StringWriter();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(res("data-HU-2023.csv"),
                StandardCharsets.UTF_8))) {
            Comext.writeData(w, flow(), s, codelists(s), in, UPSTREAM, levels, "HU partner=WORLD,DE", NOW);
        }
        return w.toString();
    }

    static Model parse(String ttl, String base) {
        Model m = ModelFactory.createDefaultModel();
        m.read(new StringReader(ttl), base, "TURTLE");
        return m;
    }

    @Test
    public void theUpdateIsAValidDateTime() {
        assertEquals("\"2026-11-13T11:00:00+01:00\"^^xsd:dateTime", Comext.timestamp("2026-11-13T11:00:00+0100"));
        assertEquals("\"2026-11-13T11:00:00Z\"^^xsd:dateTime", Comext.timestamp("2026-11-13T11:00:00Z"));
        assertEquals("\"2026-11\"", Comext.timestamp("2026-11"));
    }

    @Test
    public void readsTheStructureMessages() throws Exception {
        Dataflow f = flow();
        assertEquals("DS-045409", f.id());
        assertEquals("1.0", f.version());
        assertEquals("EU trade since 1988 by HS2-4-6 and CN8", f.names().get("en"));
        assertEquals("2026-11-13T11:00:00+0100", f.updated());
        assertEquals("DS-045409", f.structureId());
        assertEquals("6.7", f.structureVersion());

        Structure s = structure();
        assertEquals(List.of("freq", "reporter", "partner", "product", "flow", "indicators", "TIME_PERIOD"),
                s.dimensions().stream().map(Dimension::id).toList());
        assertEquals("CXT_NC", s.dimension("product").codelistId());
        assertEquals("11.0", s.dimension("product").codelistVersion());
        assertEquals("CXT_FREE_ISO", s.dimension("partner").codelistId());
        assertTrue(s.dimension("TIME_PERIOD").time());
        assertFalse(s.dimension("TIME_PERIOD").coded());
        assertEquals(List.of("OBS_VALUE"), s.measures());

        Codelist nc = Sdmx.codelist(res("codelist-CXT_NC.xml"));
        assertEquals("CXT_NC", nc.id());
        assertEquals(7, nc.codes().size());
        assertTrue(nc.codes().get("8703").get("en").startsWith("Motor cars and other motor vehicles"));
        assertEquals(Set.of("en", "fr", "de"), nc.codes().get("8703").keySet());
    }

    /** The reading side: Germany's share of Hungary's 2023 exports, as app-hungary computes it. */
    @Test
    public void germanysShareOfExportsIsTheFactbooks() throws Exception {
        Model m = parse(data(Set.of()), DOC);
        String q = "PREFIX dim: <" + DIM + "> PREFIX skos: <" + SKOS + ">\n"
                + "SELECT ?part ?total WHERE {\n"
                + " ?o dim:dim-partner/skos:notation \"DE\" ; dim:dim-product/skos:notation \"TOTAL\" ;\n"
                + "    dim:dim-flow/skos:notation \"2\" ; dim:dim-indicators/skos:notation \"VALUE_IN_EUROS\" ;\n"
                + "    dim:dim-TIME_PERIOD ?y ; dim:measure-OBS_VALUE ?part .\n"
                + " ?w dim:dim-partner/skos:notation \"WORLD\" ; dim:dim-product/skos:notation \"TOTAL\" ;\n"
                + "    dim:dim-flow/skos:notation \"2\" ; dim:dim-indicators/skos:notation \"VALUE_IN_EUROS\" ;\n"
                + "    dim:dim-TIME_PERIOD ?y ; dim:measure-OBS_VALUE ?total .\n"
                + " FILTER (?y = \"2023\"^^<http://www.w3.org/2001/XMLSchema#gYear>) }";
        try (var qe = QueryExecutionFactory.create(q, m)) {
            var rs = qe.execSelect();
            assertTrue(rs.hasNext());
            QuerySolution s = rs.next();
            BigDecimal share = new BigDecimal(s.getLiteral("part").getLexicalForm()).multiply(BigDecimal.valueOf(100))
                    .divide(new BigDecimal(s.getLiteral("total").getLexicalForm()), 1, RoundingMode.HALF_UP);
            // Factbook: Germany 25%; Comext's community concept: 25.9
            assertEquals(new BigDecimal("25.9"), share);
            assertFalse(rs.hasNext());
        }
    }

    @Test
    public void everyObservationHasPeriodValueAndUnit() throws Exception {
        Model m = parse(data(Set.of()), DOC);
        Resource ds = m.getResource(ROOT + "da/DS-045409#ds");
        List<Resource> obs = m.listSubjectsWithProperty(m.getProperty(QB + "dataSet"), ds).toList();
        assertEquals(60, obs.size());
        Property unit = m.getProperty("http://purl.org/linked-data/sdmx/2009/attribute#unitMeasure");
        for (Resource o : obs) {
            assertTrue(o.hasProperty(RDF.type, m.getResource(QB + "Observation")));
            Literal y = o.getProperty(m.getProperty(DIM + "dim-TIME_PERIOD")).getLiteral();
            assertEquals("2023", y.getLexicalForm());
            assertEquals("http://www.w3.org/2001/XMLSchema#gYear", y.getDatatypeURI());
            Literal v = o.getProperty(m.getProperty(DIM + "measure-OBS_VALUE")).getLiteral();
            assertEquals("http://www.w3.org/2001/XMLSchema#decimal", v.getDatatypeURI());
            assertTrue(o.hasProperty(unit));
        }
        Resource eur = m.getResource(DIM + "unit-EUR");
        assertTrue(m.contains(eur, m.getProperty(SKOS + "exactMatch"),
                m.getResource("http://qudt.org/vocab/unit/CCY_EUR")));
        assertTrue(m.contains(eur, RDFS.label, m.createLiteral("euro", "en")));
        Resource suppl = m.getResource(DIM + "unit-SUPPL");
        assertTrue(m.contains(null, unit, suppl));
        assertFalse(suppl.hasProperty(m.getProperty(SKOS + "exactMatch")));
    }

    @Test
    public void codesAreDescribedInTheSameDocument() throws Exception {
        Model m = parse(data(Set.of()), DOC);
        Resource de = m.getResource(ROOT + "cl/cxt_free_iso#code-DE");
        assertTrue(m.contains(de, m.getProperty(SKOS + "notation"), "DE"));
        assertTrue(m.contains(de, RDFS.label,
                m.createLiteral("Germany (incl. German Democratic Republic 'DD' from 1991) (DE)", "en")));
        assertTrue(m.contains(de, m.getProperty(SKOS + "prefLabel"),
                m.createLiteral("Deutschland (inkl. Deutsche Demokratische Republik 'DD' ab 1991)", "de")));
        Resource car = m.getResource(ROOT + "cl/cxt_nc#code-8703");
        assertTrue(m.contains(car, m.getProperty(SKOS + "notation"), "8703"));
        assertTrue(car.getProperty(RDFS.label).getString().endsWith("(8703)"));
        // the reporter is the same code as a partner would be
        assertTrue(m.contains(null, m.getProperty(DIM + "dim-reporter"),
                m.getResource(ROOT + "cl/cxt_free_iso#code-HU")));
        Resource doc = m.getResource(DOC);
        assertTrue(doc.hasProperty(m.getProperty("http://purl.org/dc/terms/license"),
                m.getResource("https://creativecommons.org/licenses/by/4.0/")));
        assertTrue(doc.getProperty(m.getProperty("http://purl.org/dc/terms/rights")).getString()
                .startsWith("Source: Eurostat, Comext, DS-045409"));
        assertTrue(doc.hasProperty(m.getProperty("http://www.w3.org/ns/prov#hadPrimarySource"),
                m.getResource(UPSTREAM)));
    }

    @Test
    public void levelKeepsOneLengthOfProductCode() throws Exception {
        String ttl = data(Set.of(4));
        Model m = parse(ttl, DOC);
        Set<String> products = new java.util.TreeSet<>();
        m.listObjectsOfProperty(m.getProperty(DIM + "dim-product")).forEachRemaining(
                n -> products.add(n.asResource().getProperty(m.getProperty(SKOS + "notation")).getString()));
        // 01XX: chapter 01, not elsewhere specified (confidential), at the heading level
        // TOTAL stays: the whole a heading's share is of
        assertEquals(Set.of("01XX", "8703", "8708", "TOTAL"), products);
        assertEquals(32, m.listSubjectsWithProperty(RDF.type, m.getResource(QB + "Observation")).toList().size());
        assertTrue(ttl.contains("28 rows of other product levels dropped"));
    }

    @Test
    public void noHostAndNoSyntheticBaseInTheBytes() throws Exception {
        String ttl = data(Set.of());
        assertFalse(ttl.contains("estatwrap.example"));
        assertFalse(ttl.contains("wunderfacts.com"));
        assertFalse(ttl.contains("relative.invalid"));
    }

    /** A code IRI in a data document names a subject of the code list document, and so on. */
    @Test
    public void linksResolveToTheirDocuments() throws Exception {
        Model data = parse(data(Set.of()), DOC);

        StringWriter w = new StringWriter();
        Comext.writeCodelist(w, Sdmx.codelist(res("codelist-CXT_NC.xml")), "https://upstream.example/cl", NOW);
        Model cl = parse(w.toString(), ROOT + "cl/cxt_nc");
        Resource car = cl.getResource(ROOT + "cl/cxt_nc#code-8703");
        assertTrue(cl.contains(car, RDF.type, cl.getResource(SKOS + "Concept")));
        assertTrue(cl.contains(car, cl.getProperty(SKOS + "inScheme"), cl.getResource(ROOT + "cl/cxt_nc#cl")));
        assertTrue(data.contains(null, data.getProperty(DIM + "dim-product"), data.getResource(car.getURI())));

        w = new StringWriter();
        Comext.writeStructure(w, flow(), structure(), "https://upstream.example/ds", NOW);
        Model ds = parse(w.toString(), ROOT + "ds/DS-045409");
        for (String p : List.of("dim-partner", "dim-product", "dim-TIME_PERIOD", "measure-OBS_VALUE")) {
            Resource r = ds.getResource(DIM + p);
            assertTrue(p, ds.contains(r, RDF.type, (org.apache.jena.rdf.model.RDFNode) null));
            assertTrue(p, data.contains(null, data.getProperty(DIM + p)));
        }
        String sdmx = "http://purl.org/linked-data/sdmx/2009/dimension#";
        var sub = ds.getProperty("http://www.w3.org/2000/01/rdf-schema#subPropertyOf");
        assertTrue(ds.contains(ds.getResource(DIM + "dim-reporter"), sub, ds.getResource(sdmx + "refArea")));
        assertTrue(ds.contains(ds.getResource(DIM + "dim-TIME_PERIOD"), sub, ds.getResource(sdmx + "refPeriod")));
        assertEquals(2, ds.listStatements(null, sub, (org.apache.jena.rdf.model.RDFNode) null).toList().size());
        assertTrue(ds.contains(ds.getResource(DIM + "dim-product"), ds.getProperty(QB + "codeList"),
                ds.getResource(ROOT + "cl/cxt_nc#cl")));
        assertTrue(ds.contains(ds.getResource(DIM + "unit-EUR"), RDF.type, ds.getResource(SKOS + "Concept")));

        w = new StringWriter();
        Comext.writeDataset(w, flow(), structure(), "https://upstream.example/df", NOW);
        Model set = parse(w.toString(), ROOT + "da/DS-045409");
        Resource dataset = set.getResource(ROOT + "da/DS-045409#ds");
        assertTrue(set.contains(dataset, RDF.type, set.getResource(QB + "DataSet")));
        assertTrue(set.contains(dataset, set.getProperty(QB + "structure"), set.getResource(DIM + "ds")));
        assertTrue(set.contains(dataset, set.getProperty("http://www.w3.org/ns/hydra/core#search")));
    }

    @Test
    public void aHeaderWithoutAColumnIsRefused() throws Exception {
        try {
            Comext.columns("STRUCTURE,STRUCTURE_ID,freq,reporter,partner,product,flow,TIME_PERIOD,OBS_VALUE",
                    structure());
            fail();
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("lacks indicators"));
        }
    }

    @Test
    public void aCutIsStated() throws Exception {
        int max = Comext.MAX_OBS;
        Comext.MAX_OBS = 5;
        try {
            String ttl = data(Set.of());
            assertEquals(5, parse(ttl, DOC).listSubjectsWithProperty(RDF.type,
                    org.apache.jena.rdf.model.ResourceFactory.createResource(QB + "Observation")).toList().size());
            assertTrue(ttl.contains("Incomplete: stopped after 5 observations"));
        } finally {
            Comext.MAX_OBS = max;
        }
    }

    @Test
    public void aMissingValueIsNoValue() throws Exception {
        Structure s = structure();
        String csv = "STRUCTURE,STRUCTURE_ID,freq,reporter,partner,product,flow,indicators,TIME_PERIOD,OBS_VALUE\n"
                + "dataflow,ESTAT:DS-045409(1.0),A,HU,DE,8703,2,VALUE_IN_EUROS,2023,\n";
        StringWriter w = new StringWriter();
        Comext.writeData(w, flow(), s, codelists(s), new BufferedReader(new StringReader(csv)), UPSTREAM,
                Set.of(), "HU", NOW);
        Model m = parse(w.toString(), DOC);
        assertFalse(m.contains(null, m.getProperty(DIM + "measure-OBS_VALUE")));
        assertTrue(w.toString().contains("Comext gives no value."));
    }
}
