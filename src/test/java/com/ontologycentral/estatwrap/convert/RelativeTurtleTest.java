package com.ontologycentral.estatwrap.convert;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.xml.transform.Templates;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamSource;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.junit.Test;

/** /ds/{id} and /cl/{id} as Turtle, from Eurostat answers recorded 2026-12-19. No network. */
public class RelativeTurtleTest {

    static final String ROOT = "https://estatwrap.example/some/where/";
    static final String SKOS = "http://www.w3.org/2004/02/skos/core#";

    private static Templates templates(String xsl) throws Exception {
        return TransformerFactory.newInstance("net.sf.saxon.TransformerFactoryImpl", null)
                .newTemplates(new StreamSource(new File("src/main/webapp/WEB-INF/" + xsl)));
    }

    private static Reader recorded(String name) {
        return new InputStreamReader(RelativeTurtleTest.class.getResourceAsStream("/structure/" + name),
                StandardCharsets.UTF_8);
    }

    private static byte[] ds() throws Exception {
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        new Ds().convert(recorded("datastructure-NAMA_10_GDP.xml"), os, templates("ds2rdf.xsl").newTransformer());
        return os.toByteArray();
    }

    private static byte[] cl(Templates t) throws Exception {
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        new Cl().convert(recorded("codelist-FREQ.xml"), os, t.newTransformer());
        return os.toByteArray();
    }

    private static String turtle(byte[] rdfXml) {
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        RelativeTurtle.write(rdfXml, os);
        return os.toString(StandardCharsets.UTF_8);
    }

    private static Model parse(byte[] doc, String base, String lang) {
        Model m = ModelFactory.createDefaultModel();
        m.read(new ByteArrayInputStream(doc), base, lang);
        return m;
    }

    private static Model sameTriples(byte[] rdfXml, String ttl, String base) {
        Model expected = parse(rdfXml, base, "RDF/XML");
        Model actual = parse(ttl.getBytes(StandardCharsets.UTF_8), base, "TURTLE");
        assertFalse(expected.isEmpty());
        assertTrue("missing " + expected.difference(actual).listStatements().toList()
                + " extra " + actual.difference(expected).listStatements().toList(),
                expected.isIsomorphicWith(actual));
        return actual;
    }

    private static void noHost(String ttl) {
        assertFalse(ttl, ttl.contains("estatwrap.invalid"));
        assertFalse(ttl, ttl.contains("</"));
        assertFalse(ttl, ttl.contains("wunderfacts.com"));
        assertFalse(ttl, ttl.contains("ontologycentral.com"));
        assertFalse(ttl, ttl.toLowerCase().contains("@base") || ttl.contains("BASE "));
    }

    @Test
    public void structureHasTheSameTriplesUnderAnyMount() throws Exception {
        byte[] xml = ds();
        String ttl = turtle(xml);
        noHost(ttl);
        sameTriples(xml, ttl, "http://localhost:8080/ds/nama_10_gdp");
        Model m = sameTriples(xml, ttl, ROOT + "ds/nama_10_gdp");
        assertTrue(m.contains(m.getResource(ROOT + "ds/nama_10_gdp#dim-geo"),
                m.getProperty("http://purl.org/linked-data/cube#codeList"),
                m.getResource(ROOT + "cl/geo#cl-GEO")));
    }

    /** The types and ranges are those of the values in /da. */
    @Test
    public void structureDeclaresWhatTheDataHas() throws Exception {
        String qb = "http://purl.org/linked-data/cube#";
        String xsd = "http://www.w3.org/2001/XMLSchema#";
        String ds = ROOT + "ds/nama_10_gdp#";
        Model m = parse(ds(), ROOT + "ds/nama_10_gdp", "RDF/XML");
        var type = org.apache.jena.vocabulary.RDF.type;
        var range = org.apache.jena.vocabulary.RDFS.range;
        for (String d : java.util.List.of("freq", "unit", "na_item", "geo", "TIME_PERIOD")) {
            var dim = m.getResource(ds + "dim-" + d);
            boolean time = d.equals("TIME_PERIOD");
            assertTrue(d, m.contains(dim, type, m.getResource(qb + "DimensionProperty")));
            assertEquals(d, !time, m.contains(dim, type, m.getResource(qb + "CodedProperty")));
            assertEquals(d, time ? xsd + "string" : SKOS + "Concept", dim.getProperty(range).getResource().getURI());
        }
        assertEquals(xsd + "decimal",
                m.getResource(ds + "measure-OBS_VALUE").getProperty(range).getResource().getURI());
        var status = m.getResource(ds + "component-obsStatus");
        assertTrue(m.contains(m.getResource(ds + "ds"), m.getProperty(qb + "component"), status));
        assertEquals("http://purl.org/linked-data/sdmx/2009/attribute#obsStatus",
                status.getProperty(m.getProperty(qb + "attribute")).getResource().getURI());
        assertFalse(status.getProperty(m.getProperty(qb + "componentRequired")).getBoolean());
    }

    @Test
    public void structureHasTheTitlesOfTheDataset() throws Exception {
        var t = templates("ds2rdf.xsl").newTransformer();
        t.setParameter("title-en", "GDP & main components");
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        new Ds().convert(recorded("datastructure-NAMA_10_GDP.xml"), os, t);
        Model m = parse(os.toByteArray(), ROOT + "ds/nama_10_gdp", "RDF/XML");
        var titles = m.listStatements(null, m.getProperty("http://purl.org/dc/terms/title"),
                (org.apache.jena.rdf.model.RDFNode) null).toList();
        assertEquals(1, titles.size());
        assertEquals(ROOT + "da/nama_10_gdp#ds", titles.get(0).getSubject().getURI());
        assertEquals(m.createLiteral("GDP & main components", "en"), titles.get(0).getObject());
    }

    /** The filters of /da/{id}, for a client that has not loaded the data. */
    @Test
    public void structureHasTheSearchTemplateOfTheDataset() throws Exception {
        String hydra = "http://www.w3.org/ns/hydra/core#";
        Model m = parse(ds(), ROOT + "ds/nama_10_gdp", "RDF/XML");
        var t = m.getResource(ROOT + "da/nama_10_gdp#ds").getProperty(m.getProperty(hydra + "search")).getResource();
        assertEquals("../da/nama_10_gdp{?freq,unit,na_item,geo,TIME_PERIOD}",
                t.getProperty(m.getProperty(hydra + "template")).getString());
        var mappings = t.listProperties(m.getProperty(hydra + "mapping")).toList();
        assertEquals(5, mappings.size());
        for (var s : mappings) {
            String v = s.getProperty(m.getProperty(hydra + "variable")).getString();
            var dim = s.getProperty(m.getProperty(hydra + "property")).getResource();
            assertEquals(ROOT + "ds/nama_10_gdp#dim-" + v, dim.getURI());
            assertTrue(v, m.contains(null, m.getProperty("http://purl.org/linked-data/cube#dimension"), dim));
            assertEquals(v.equals("TIME_PERIOD") ? com.ontologycentral.estatwrap.DataFilter.TIME_PATTERN
                    : com.ontologycentral.estatwrap.DataFilter.CODE_PATTERN,
                    s.getProperty(m.getProperty("http://www.w3.org/ns/shacl#pattern")).getString());
        }
    }

    @Test
    public void codeListHasTheSameTriplesAndTheNames() throws Exception {
        byte[] xml = cl(templates("cl2rdf.xsl"));
        String ttl = turtle(xml);
        noHost(ttl);
        Model m = sameTriples(xml, ttl, ROOT + "cl/freq");
        assertTrue(m.contains(m.getResource(ROOT + "cl/freq#code-P"), m.getProperty(SKOS + "prefLabel"),
                m.createLiteral("Mehrjährig", "de")));
    }

    /** A chart asks for several code lists at once; a Transformer is not thread-safe. */
    @Test
    public void conversionsAtTheSameTimeDoNotDisturbEachOther() throws Exception {
        Templates t = templates("cl2rdf.xsl");
        long size = parse(cl(t), ROOT + "cl/freq", "RDF/XML").size();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<byte[]>> jobs = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                jobs.add(() -> cl(t));
            }
            for (Future<byte[]> f : pool.invokeAll(jobs)) {
                assertEquals(size, parse(f.get(), ROOT + "cl/freq", "RDF/XML").size());
            }
        } finally {
            pool.shutdown();
        }
    }
}
