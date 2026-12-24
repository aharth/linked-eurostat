package com.ontologycentral.estatwrap.convert;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.jena.query.QueryExecutionFactory;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDF;
import org.junit.Test;

/** /da/{id} Turtle from a filtered Eurostat answer (recorded 2026-11-21). No network. */
public class DaTurtleTest {

    static final String TSV = "freq,unit,sex,age,geo\\TIME_PERIOD\t2023 \t2024 \n"
            + "A,NR,T,TOTAL,DE254\t523734 b\t526606 \n"
            + "A,NR,T,TOTAL,DE255\t40812 b\t40994 \n";

    static final String DOC = "https://estatwrap.example/da/demo_r_pjanaggr3";
    static final String UPSTREAM = "https://ec.europa.eu/eurostat/api/dissemination/sdmx/3.0/data/dataflow/ESTAT/"
            + "demo_r_pjanaggr3/1.0?format=tsv&compress=false&c%5Bgeo%5D=DE254%2CDE255";

    private static String turtle() throws Exception {
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        Da.convertWithSdmx3IdentifiersToTurtle(os, null, "demo_r_pjanaggr3", new StringReader(TSV), UPSTREAM);
        return os.toString(StandardCharsets.UTF_8);
    }

    private static Model parse(String ttl, String base) {
        Model m = ModelFactory.createDefaultModel();
        m.read(new StringReader(ttl), base, "TURTLE");
        return m;
    }

    @Test
    public void filteredViewObservationsBelongToTheWholeDataset() throws Exception {
        Model m = parse(turtle(), DOC + "?geo=DE254,DE255");
        Resource ds = m.getResource(DOC + "#ds");
        assertTrue(m.contains(ds, RDF.type, m.getResource("http://purl.org/linked-data/cube#DataSet")));
        assertTrue(m.contains(ds, m.getProperty("http://purl.org/dc/terms/identifier"), "demo_r_pjanaggr3"));
        assertEquals(4, m.listSubjectsWithProperty(
                m.getProperty("http://purl.org/linked-data/cube#dataSet"), ds).toList().size());
        assertTrue(m.contains(null, m.getProperty("http://www.w3.org/ns/prov#used"), m.getResource(UPSTREAM)));
    }

    @Test
    public void templateHasOneMappingPerDimensionWithWorkingExamples() throws Exception {
        Model m = parse(turtle(), DOC);
        String q = "PREFIX hydra: <http://www.w3.org/ns/hydra/core#> PREFIX sh: <http://www.w3.org/ns/shacl#>"
                + " PREFIX skos: <http://www.w3.org/2004/02/skos/core#>"
                + " SELECT ?t ?v ?p ?ex ?prop WHERE { <" + DOC + "#ds> hydra:search ?s . ?s a hydra:IriTemplate ;"
                + " hydra:template ?t ; hydra:mapping ?mp ; hydra:operation ?op . ?op hydra:method \"GET\" ."
                + " ?mp hydra:variable ?v ; hydra:required false ; sh:pattern ?p ; skos:example ?ex ;"
                + " hydra:property ?prop }";
        Set<String> vars = new HashSet<>();
        try (var qe = QueryExecutionFactory.create(q, m)) {
            var rs = qe.execSelect();
            while (rs.hasNext()) {
                QuerySolution s = rs.next();
                assertEquals("demo_r_pjanaggr3{?freq,unit,sex,age,geo,TIME_PERIOD}",
                        s.getLiteral("t").getString());
                String ex = s.getLiteral("ex").getString();
                assertTrue(ex + " fails its own pattern",
                        Pattern.matches(s.getLiteral("p").getString(), ex));
                vars.add(s.getLiteral("v").getString());
                assertEquals("https://estatwrap.example/ds/demo_r_pjanaggr3#dim-" + s.getLiteral("v").getString(),
                        s.getResource("prop").getURI());
            }
        }
        assertEquals(Set.of(List.of("freq", "unit", "sex", "age", "geo", "TIME_PERIOD").toArray()), vars);
    }

    @Test
    public void hostNeverAppears() throws Exception {
        String ttl = turtle();
        assertFalse(ttl.contains("estatwrap.example"));
        assertFalse(ttl.contains("estatwrap.ontologycentral.com"));
        assertFalse(ttl.contains("wunderfacts.com"));
        Model m = parse(ttl, DOC);
        assertTrue(m.contains(m.getResource(DOC), m.getProperty("http://www.w3.org/2000/01/rdf-schema#seeAlso"),
                m.getResource("https://estatwrap.example/toc.rdf")));
    }

    @Test
    public void timestampsAreValidDateTimes() throws Exception {
        Model m = parse(turtle(), DOC);
        var dates = m.listStatements(null, m.getProperty("http://purl.org/dc/terms/date"),
                (org.apache.jena.rdf.model.RDFNode) null).toList();
        assertEquals(2, dates.size()); // the document and the transformation
        for (var d : dates) {
            var lit = d.getObject().asLiteral();
            assertTrue(lit.getLexicalForm(), lit.getDatatype().isValid(lit.getLexicalForm()));
        }
    }

    @Test
    public void aCutIsStatedInTheProvenanceAndKeepsTheNewestPeriods() throws Exception {
        int cols = Da.MAX_COLS;
        int rows = Da.MAX_ROWS;
        try {
            Da.MAX_COLS = 1;
            Da.MAX_ROWS = 2; // the header and one data line
            Model m = parse(turtle(), DOC);
            var times = m.listObjectsOfProperty(
                    m.getProperty("https://estatwrap.example/ds/demo_r_pjanaggr3#dim-TIME_PERIOD")).toList();
            assertEquals(1, times.size());
            assertEquals("2024", times.get(0).asLiteral().getString());
            // 2024 of DE254 has no flag; the 2023 "b" must not be shifted onto it
            assertFalse(m.contains(null, m.getProperty("http://www.w3.org/2000/01/rdf-schema#comment"),
                    "b (break in time series)"));
            var notes = m.listObjectsOfProperty(m.getResource(DOC + "#transformation"),
                    m.getProperty("http://www.w3.org/2000/01/rdf-schema#comment")).toList();
            String all = notes.toString();
            assertTrue(all, all.contains("stopped after 2 lines"));
            assertTrue(all, all.contains("only the newest 1 of 2 periods"));
        } finally {
            Da.MAX_COLS = cols;
            Da.MAX_ROWS = rows;
        }
        Model m = parse(turtle(), DOC);
        assertFalse(m.listObjectsOfProperty(m.getResource(DOC + "#transformation"),
                m.getProperty("http://www.w3.org/2000/01/rdf-schema#comment")).toList().toString().contains("Incomplete"));
    }

    @Test
    public void theDatasetHasItsTitles() throws Exception {
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        Da.convertWithSdmx3IdentifiersToTurtle(os, java.util.Map.of("demo_r_pjanaggr3",
                java.util.Map.of("en", "Population \"by\" NUTS 3", "de", "Bevölkerung")), "DEMO_R_PJANAGGR3",
                new StringReader(TSV), UPSTREAM);
        Model m = parse(os.toString(StandardCharsets.UTF_8), "https://estatwrap.example/da/DEMO_R_PJANAGGR3");
        Resource ds = m.getResource("https://estatwrap.example/da/DEMO_R_PJANAGGR3#ds");
        var title = m.getProperty("http://purl.org/dc/terms/title");
        assertTrue(m.contains(ds, title, m.createLiteral("Population \"by\" NUTS 3", "en")));
        assertTrue(m.contains(ds, title, m.createLiteral("Bevölkerung", "de")));
        assertFalse(parse(turtle(), DOC).contains(null, title)); // unknown: none
    }

    /** Cells as Eurostat writes them (nama_10_gdp, sbs_sc_ovw, 2026-12-23). */
    @Test
    public void flagsAreApartFromTheNumber() throws Exception {
        String tsv = "freq,geo\\TIME_PERIOD\t2017 \t2018 \t2019 \t2020 \t2021 \t2022 \t2023 \n"
                + "A,DE\t-1.0 p\t12 be\t: \t: b@C\t: @C\t1.5E3 \tx7 \n";
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        Da.convertWithSdmx3IdentifiersToTurtle(os, null, "x", new StringReader(tsv), UPSTREAM);
        Model m = parse(os.toString(StandardCharsets.UTF_8), "https://estatwrap.example/da/x");
        cell(m, "2017", "-1.0", "p", null, "p (provisional)");
        cell(m, "2018", "12", "be", null, "b (break in time series)", "e (estimated)");
        cell(m, "2019", null, null, null, ": (not available)");
        cell(m, "2020", null, "b", "C", ": (not available)", "b (break in time series)", "C (confidential)");
        cell(m, "2021", null, null, "C", ": (not available)", "C (confidential)");
        cell(m, "2022", "1500", null, null);
        status(m, "2017", "P");
        status(m, "2018", "B", "E");
        status(m, "2019"); // missing: no M
        status(m, "2020", "B");
        status(m, "2021");
        status(m, "2022");
        cell(m, "2023", null, null, null, "No value: Eurostat has \"x7\", which is not a number.");
    }

    /** Every flag Eurostat has: SDMX's code where there is one, by meaning. */
    @Test
    public void onlyFlagsWithAPublishedCodeAreObsStatus() {
        String all = "";
        for (String f : List.of("b", "d", "e", "f", "i", "m", "n", "p", "u")) {
            for (char c : Da.Cell.parse("1 " + f, "x").obsStatus()) {
                all += f + c + " ";
            }
        }
        assertEquals("bB eE fF iI pP ", all);
        assertEquals(List.of('E'), Da.Cell.parse("1 de", "x").obsStatus());
        assertEquals(List.of(), Da.Cell.parse(": @C", "x").obsStatus());
    }

    private static void status(Model m, String year, String... codes) {
        Resource o = m.listSubjectsWithProperty(
                m.getProperty("https://estatwrap.example/ds/x#dim-TIME_PERIOD"), year).next();
        Set<String> found = new HashSet<>();
        o.listProperties(m.getProperty("http://purl.org/linked-data/sdmx/2009/attribute#obsStatus"))
                .forEach(s -> found.add(s.getResource().getURI()));
        Set<String> expected = new HashSet<>();
        for (String c : codes) {
            expected.add("http://purl.org/linked-data/sdmx/2009/code#obsStatus-" + c);
        }
        assertEquals(year, expected, found);
    }

    private static void cell(Model m, String year, String value, String flag, String conf, String... notes) {
        String ds = "https://estatwrap.example/ds/x#";
        String cl = "https://estatwrap.example/cl/";
        Resource o = m.listSubjectsWithProperty(m.getProperty(ds + "dim-TIME_PERIOD"), year).next();
        var v = o.getProperty(m.getProperty(ds + "measure-OBS_VALUE"));
        assertEquals(year, value == null ? null : m.createTypedLiteral(value,
                org.apache.jena.datatypes.xsd.XSDDatatype.XSDdecimal), v == null ? null : v.getObject());
        var f = o.getProperty(m.getProperty(ds + "attr-OBS_FLAG"));
        assertEquals(year, flag == null ? null : cl + "obs_flag#code-" + flag,
                f == null ? null : f.getResource().getURI());
        var c = o.getProperty(m.getProperty(ds + "attr-CONF_STATUS"));
        assertEquals(year, conf == null ? null : cl + "conf_status#code-" + conf,
                c == null ? null : c.getResource().getURI());
        Set<String> comments = new HashSet<>();
        o.listProperties(m.getProperty("http://www.w3.org/2000/01/rdf-schema#comment"))
                .forEach(s -> comments.add(s.getString()));
        assertEquals(year, Set.of(notes), comments);
    }

    /** The CLI's RDF/XML; its element names must be names. */
    @Test
    public void rdfXmlIsWellFormed() throws Exception {
        java.io.StringWriter w = new java.io.StringWriter();
        var ch = javax.xml.stream.XMLOutputFactory.newInstance().createXMLStreamWriter(w);
        Da.convertWithSdmx3Identifiers(ch, null, "demo_r_pjanaggr3", new StringReader(TSV));
        ch.close();
        var doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new org.xml.sax.InputSource(new StringReader(w.toString())));
        assertEquals(4, doc.getElementsByTagName("dim:measure-OBS_VALUE").getLength());
        assertEquals("523734", doc.getElementsByTagName("dim:measure-OBS_VALUE").item(0).getTextContent());
        assertEquals(2, doc.getElementsByTagName("dim:attr-OBS_FLAG").getLength());
        assertEquals(2, doc.getElementsByTagName("sdmx-attribute:obsStatus").getLength());
    }
}
