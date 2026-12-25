package com.ontologycentral.estatwrap.convert;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamSource;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.junit.Test;

/** The codes a dataset uses, in /ds/{id}. No network. */
public class UsedCodesTest {

    static final String ROOT = "https://estatwrap.example/x/";
    static final String HYDRA = "http://www.w3.org/ns/hydra/core#";
    static final String SH = "http://www.w3.org/ns/shacl#";
    static final String SKOS = "http://www.w3.org/2004/02/skos/core#";

    static final String CONSTRAINT = """
            <m:S xmlns:m="urn:m" xmlns:s="urn:s"><s:CubeRegion include="true">
            <s:KeyValue id="freq"><s:Value>A</s:Value></s:KeyValue>
            <s:KeyValue id="unit"><s:Value>CP_MEUR</s:Value><s:Value>PC_GDP</s:Value></s:KeyValue>
            <s:KeyValue id="geo"><s:Value>HU</s:Value><s:Value>AT</s:Value></s:KeyValue>
            <s:KeyValue id="TIME_PERIOD"><s:Value>2003</s:Value><s:Value>2025</s:Value><s:Value>2004</s:Value></s:KeyValue>
            </s:CubeRegion></m:S>""";

    static final String LISTS = """
            <m:S xmlns:m="urn:m" xmlns:s="urn:s" xmlns:c="urn:c">
            <s:Codelist id="GEO"><c:Name xml:lang="en">Geopolitical entity</c:Name>
            <s:Code id="HU"><c:Name xml:lang="de">Ungarn</c:Name><c:Name xml:lang="en">Hungary</c:Name></s:Code>
            <s:Code id="AT"><c:Name xml:lang="en">Austria</c:Name></s:Code></s:Codelist>
            <s:Codelist id="UNIT"><s:Code id="PC_GDP"><c:Name xml:lang="en">Percentage of GDP &amp; more</c:Name></s:Code>
            </s:Codelist></m:S>""";

    private static InputStream in(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }

    /** /ds/nama_10_gdp as Turtle, read back. */
    private static Model ds(UsedCodes used, String missing) throws Exception {
        Transformer t = TransformerFactory.newInstance("net.sf.saxon.TransformerFactoryImpl", null)
                .newTemplates(new StreamSource(new File("src/main/webapp/WEB-INF/ds2rdf.xsl"))).newTransformer();
        t.setParameter("missing", missing);
        if (used != null) {
            t.setParameter("used", new DOMSource(used.toXml()));
        }
        ByteArrayOutputStream rdfXml = new ByteArrayOutputStream();
        try (InputStreamReader r = new InputStreamReader(
                UsedCodesTest.class.getResourceAsStream("/structure/datastructure-NAMA_10_GDP.xml"),
                StandardCharsets.UTF_8)) {
            new Ds().convert(r, rdfXml, t);
        }
        ByteArrayOutputStream ttl = new ByteArrayOutputStream();
        RelativeTurtle.write(rdfXml.toByteArray(), ttl);
        Model m = ModelFactory.createDefaultModel();
        m.read(new ByteArrayInputStream(ttl.toByteArray()), ROOT + "ds/nama_10_gdp", "TURTLE");
        return m;
    }

    private static Resource variable(Model m, String name) {
        return m.listSubjectsWithProperty(m.getProperty(HYDRA + "variable"), name).next();
    }

    private static List<String> in(Model m, String name) {
        var s = variable(m, name).getProperty(m.getProperty(SH + "in"));
        return s == null ? null : s.getList().asJavaList().stream().map(n -> n.asLiteral().getString()).toList();
    }

    private static String comments(Model m, Resource r) {
        StringBuilder sb = new StringBuilder();
        r.listProperties(org.apache.jena.vocabulary.RDFS.comment).forEach(s -> sb.append(s.getString()).append('\n'));
        return sb.toString();
    }

    @Test
    public void theFiltersListTheCodesInUseAndNameThem() throws Exception {
        Model m = ds(new UsedCodes(UsedCodes.constraint(in(CONSTRAINT)), UsedCodes.names(in(LISTS))), "");
        assertEquals(List.of("HU", "AT"), in(m, "geo"));
        assertEquals(List.of("CP_MEUR", "PC_GDP"), in(m, "unit"));
        assertEquals(List.of("A"), in(m, "freq"));
        assertNull(in(m, "TIME_PERIOD"));
        assertTrue(comments(m, variable(m, "TIME_PERIOD")).contains("from 2003 to 2025."));
        Resource hu = m.getResource(ROOT + "cl/geo#code-HU");
        assertEquals("HU", hu.getProperty(m.getProperty(SKOS + "notation")).getString());
        assertEquals(m.createLiteral("Hungary", "en"), hu.getProperty(m.getProperty(SKOS + "prefLabel")).getObject());
        assertEquals("Percentage of GDP & more", m.getResource(ROOT + "cl/unit#code-PC_GDP")
                .getProperty(m.getProperty(SKOS + "prefLabel")).getString());
        // a code without a name is listed, not described
        assertFalse(m.containsResource(m.getResource(ROOT + "cl/unit#code-CP_MEUR")));
    }

    @Test
    public void manyCodesAreCountedAndTheOthersStillListed() throws Exception {
        List<String> areas = new ArrayList<>();
        for (int i = 0; i < 700; i++) {
            areas.add("X" + i);
        }
        UsedCodes used = new UsedCodes(Map.of("geo", areas, "unit", List.of("PC_GDP"), "freq", List.of("A")), Map.of());
        assertEquals(Set.of("unit", "freq"), used.listed());
        Model m = ds(used, "");
        assertNull(in(m, "geo"));
        assertEquals("X0", variable(m, "geo").getProperty(m.getProperty(SKOS + "example")).getString());
        assertTrue(comments(m, variable(m, "geo")).contains("uses 700 codes"));
        assertEquals(List.of("PC_GDP"), in(m, "unit"));
    }

    @Test
    public void saysWhatIsMissing() throws Exception {
        Model m = ds(null, "codes");
        assertNull(in(m, "geo"));
        assertTrue(comments(m, m.getResource(ROOT + "ds/nama_10_gdp")).contains("could not be read"));
        m = ds(new UsedCodes(UsedCodes.constraint(in(CONSTRAINT)), Map.of()), "names");
        assertEquals(List.of("HU", "AT"), in(m, "geo"));
        assertTrue(comments(m, m.getResource(ROOT + "ds/nama_10_gdp")).contains("names of the codes"));
        m = ds(null, "");
        assertFalse(comments(m, m.getResource(ROOT + "ds/nama_10_gdp")).contains("could not"));
    }

    @Test
    public void anAnswerWithoutCodesIsAnError() {
        assertThrows(IOException.class, () -> UsedCodes.constraint(in("<x/>")));
        assertThrows(IOException.class, () -> UsedCodes.names(in("<x/>")));
        assertThrows(IOException.class, () -> UsedCodes.constraint(in("not XML")));
    }
}
