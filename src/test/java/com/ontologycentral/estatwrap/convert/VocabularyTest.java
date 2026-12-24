package com.ontologycentral.estatwrap.convert;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.xml.transform.Source;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Statement;
import org.junit.Test;

/** /df, /dc and toc.rdf use terms that exist, from Eurostat answers recorded 2026-12-19. No network. */
public class VocabularyTest {

    static final String DCT = "http://purl.org/dc/terms/";
    static final String DCAT = "http://www.w3.org/ns/dcat#";
    static final String BASE = "https://estatwrap.example/x/y/";

    private static Model convert(String xsl, Source in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        TransformerFactory.newInstance("net.sf.saxon.TransformerFactoryImpl", null)
                .newTransformer(new StreamSource(new File("src/main/webapp/WEB-INF/" + xsl)))
                .transform(in, new StreamResult(out));
        Model m = ModelFactory.createDefaultModel();
        m.read(new ByteArrayInputStream(out.toByteArray()), BASE + "doc", "RDF/XML");
        return m;
    }

    private static Source recorded(String name) {
        InputStream in = VocabularyTest.class.getResourceAsStream("/structure/" + name);
        return new StreamSource(in);
    }

    /** The one period of the model has exactly this start and end. */
    private static void period(Model m, String start, String end, XSDDatatype type) {
        List<Statement> t = m.listStatements(null, m.getProperty(DCT + "temporal"), (String) null).toList();
        assertEquals(1, t.size());
        var p = t.get(0).getResource();
        assertEquals(m.createTypedLiteral(start, type), p.getProperty(m.getProperty(DCAT + "startDate")).getObject());
        assertEquals(m.createTypedLiteral(end, type), p.getProperty(m.getProperty(DCAT + "endDate")).getObject());
        assertEquals(1, p.listProperties(m.getProperty(DCAT + "startDate")).toList().size());
    }

    @Test
    public void dataflow() throws Exception {
        Model m = convert("df2rdf.xsl", recorded("dataflow-EI_BSCO_M.xml"));
        period(m, "1980-01", "2026-11", XSDDatatype.XSDgYearMonth);
        assertTrue(m.contains(m.getResource(BASE + "doc#df"), m.getProperty(DCT + "conformsTo"),
                m.getResource(BASE.replace("y/", "") + "ds/ei_bsco_m#ds")));
        assertEquals(1, m.listStatements(m.getResource(BASE + "doc#df"), m.getProperty(DCT + "modified"),
                (String) null).toList().size());
    }

    @Test
    public void dataConstraint() throws Exception {
        period(convert("dc2rdf.xsl", recorded("dataconstraint-EI_BSCO_M.xml")), "1980-01", "2026-11",
                XSDDatatype.XSDgYearMonth);
    }

    @Test
    public void tableOfContentsTypesWhatXsdHasATypeFor() throws Exception {
        period(toc("2014", "2025"), "2014", "2025", XSDDatatype.XSDgYear);
        period(toc("2014-01-31", "2025-12-01"), "2014-01-31", "2025-12-01", XSDDatatype.XSDdate);
        period(toc("2014-Q1", "2025-Q4"), "2014-Q1", "2025-Q4", XSDDatatype.XSDstring);
    }

    private static Model toc(String start, String end) throws Exception {
        return convert("toc-rdf.xsl", new StreamSource(new StringReader(
                "<nt:tree xmlns:nt='urn:eu.europa.ec.eurostat.navtree'><nt:leaf><nt:title language='en'>x</nt:title>"
                + "<nt:code>x</nt:code><nt:lastUpdate>26.11.2026</nt:lastUpdate><nt:dataStart>" + start
                + "</nt:dataStart><nt:dataEnd>" + end + "</nt:dataEnd></nt:leaf></nt:tree>")));
    }

    @Test
    public void everyTypedValueOfADataflowIsValid() throws Exception {
        Model m = convert("df2rdf.xsl", recorded("dataflow-EI_BSCO_M.xml"));
        m.listStatements().forEach(s -> assertTrue(s.toString(),
                !s.getObject().isLiteral() || s.getLiteral().asNode().getLiteral().isWellFormed()));
        assertTrue(m.contains(null, m.getProperty(DCT + "modified"),
                m.createTypedLiteral("2026-11-27T11:00:00+01:00", XSDDatatype.XSDdateTime)));
    }

    /** Eurostat lists some datasets below another one. */
    @Test
    public void datasetsBelowADatasetAreListed() throws Exception {
        String leaf = "<nt:leaf><nt:title language='en'>%1$s</nt:title><nt:code>%1$s</nt:code>%2$s</nt:leaf>";
        String tree = "<nt:tree xmlns:nt='urn:eu.europa.ec.eurostat.navtree'><nt:branch><nt:title language='en'>b"
                + "</nt:title><nt:code>b</nt:code><nt:children>"
                + leaf.formatted("parent", "<nt:children>" + leaf.formatted("below", "") + "</nt:children>")
                + leaf.formatted("next", "") + "</nt:children></nt:branch></nt:tree>";
        Model m = convert("toc-rdf.xsl", new StreamSource(new StringReader(tree)));
        ByteArrayOutputStream html = new ByteArrayOutputStream();
        TransformerFactory.newInstance("net.sf.saxon.TransformerFactoryImpl", null)
                .newTransformer(new StreamSource(new File("src/main/webapp/WEB-INF/toc-html.xsl")))
                .transform(new StreamSource(new StringReader(tree)), new StreamResult(html));
        for (String id : List.of("parent", "below", "next")) {
            assertTrue(id, m.contains(m.getResource(BASE + "id/" + id), m.getProperty(DCT + "identifier"), id));
            assertTrue(id, html.toString("UTF-8").contains("\"./id/" + id + "\""));
        }
        assertEquals(java.util.Map.of("parent", "parent", "below", "below", "next", "next"),
                new ToC(new ByteArrayInputStream(tree.getBytes("UTF-8")), "UTF-8").convert());
    }

    @Test
    public void titlesInEveryLanguageAndWhole() throws Exception {
        String toc = "<nt:tree xmlns:nt='urn:eu.europa.ec.eurostat.navtree'><nt:leaf><nt:title language='en'>"
                + "Food &amp; drink</nt:title><nt:title language='de'>Essen</nt:title><nt:code>x</nt:code>"
                + "</nt:leaf></nt:tree>";
        assertEquals(java.util.Map.of("x", java.util.Map.of("en", "Food & drink", "de", "Essen")),
                new ToC(new ByteArrayInputStream(toc.getBytes("UTF-8")), "UTF-8").titles());
        assertEquals(java.util.Map.of("x", "Food & drink"),
                new ToC(new ByteArrayInputStream(toc.getBytes("UTF-8")), "UTF-8").convert());
    }

    /** /index names refArea and refPeriod; the structures tie their own dimensions to them. */
    @Test
    public void areaAndPeriodAreTiedToTheSharedDimensions() throws Exception {
        Model m = convert("ds2rdf.xsl", new StreamSource(new StringReader(
                "<s:DataStructure xmlns:s='http://www.sdmx.org/resources/sdmxml/schemas/v3_0/structure' id='X'>"
                + "<s:DataStructureComponents><s:DimensionList><s:Dimension id='geo'/><s:Dimension id='partner'/>"
                + "<s:TimeDimension id='TIME_PERIOD'/></s:DimensionList></s:DataStructureComponents>"
                + "</s:DataStructure>")));
        String sdmx = "http://purl.org/linked-data/sdmx/2009/dimension#";
        var sub = m.getProperty("http://www.w3.org/2000/01/rdf-schema#subPropertyOf");
        assertTrue(m.contains(m.getResource(BASE + "doc#dim-geo"), sub, m.getResource(sdmx + "refArea")));
        assertTrue(m.contains(m.getResource(BASE + "doc#dim-TIME_PERIOD"), sub, m.getResource(sdmx + "refPeriod")));
        assertEquals(2, m.listStatements(null, sub, (org.apache.jena.rdf.model.RDFNode) null).toList().size());
    }

    @Test
    public void noStylesheetWritesATermThatDoesNotExist() throws Exception {
        for (File f : new File("src/main/webapp/WEB-INF").listFiles((d, n) -> n.endsWith(".xsl"))) {
            String s = Files.readString(Path.of(f.getPath()));
            for (String t : List.of("dcat:temporalCoverage", "dcat:updateDate", "dcat:conformsTo", "dcterms:start",
                    "dcterms:end", "qb:DataConstraint")) {
                assertFalse(f.getName() + " " + t, s.contains("<" + t));
            }
        }
    }
}
