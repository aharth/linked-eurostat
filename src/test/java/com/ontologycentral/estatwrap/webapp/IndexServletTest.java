package com.ontologycentral.estatwrap.webapp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.junit.Test;

/** /index in both forms. No network. */
public class IndexServletTest {

    static final String ROOT = "https://estatwrap.example/some/where/";
    static final String PROV = "http://www.w3.org/ns/prov#";

    private static Model parse(byte[] doc, String base, String lang) {
        Model m = ModelFactory.createDefaultModel();
        m.read(new ByteArrayInputStream(doc), base, lang);
        return m;
    }

    @Test
    public void saysTheSameInEveryFormAndUnderEveryName() throws Exception {
        byte[] ttl = IndexServlet.turtle();
        byte[] rdf = IndexServlet.rdfXml(ttl);
        Model m = parse(ttl, ROOT + "index", "TURTLE");
        assertTrue(m.isIsomorphicWith(parse(ttl, ROOT + "index.ttl", "TURTLE")));
        assertTrue(m.isIsomorphicWith(parse(rdf, ROOT + "index", "RDF/XML")));
        assertTrue(m.isIsomorphicWith(parse(rdf, ROOT + "index.rdf", "RDF/XML")));
        assertTrue(m.contains(m.getResource(ROOT + "index"), m.getProperty(PROV + "wasAttributedTo"),
                m.getResource(ROOT + "index#estatwrap")));
        for (byte[] doc : List.of(ttl, rdf)) {
            String s = new String(doc, StandardCharsets.UTF_8);
            assertFalse(s, s.contains("estatwrap.invalid"));
            assertFalse(s, s.contains("wunderfacts.com"));
            assertFalse("not filled in: " + s, s.contains("${") || s.contains("@CODE@") || s.contains("@TIME@"));
        }
    }

    @Test
    public void negotiates() {
        assertEquals("ttl", IndexServlet.suffix("/index", null));
        assertEquals("ttl", IndexServlet.suffix("/index", "*/*"));
        assertEquals("rdf", IndexServlet.suffix("/index", "application/rdf+xml, text/turtle;q=0.5"));
        assertEquals("rdf", IndexServlet.suffix("/index.rdf", "text/turtle"));
        assertNull(IndexServlet.suffix("/index", "text/html"));
    }

    @Test
    public void revalidates() {
        assertTrue(IndexServlet.matches("\"x\", W/\"a\"", "\"a\""));
        assertFalse(IndexServlet.matches("\"x\"", "\"a\""));
        assertFalse(IndexServlet.matches(null, "\"a\""));
    }

    /** Every stylesheet attributes its document to the one agent, none mints its own. */
    @Test
    public void stylesheetsNameTheAgentOfTheIndex() throws Exception {
        for (String x : List.of("cl2rdf", "cs2rdf", "dc2rdf", "df2rdf", "ds2rdf", "toc-rdf", "codelists-rdf",
                "feed-rss2rdf")) {
            String s = Files.readString(Path.of("src/main/webapp/WEB-INF/" + x + ".xsl"));
            String agent = (x.endsWith("2rdf") && !x.startsWith("feed") ? "../" : "") + "index#estatwrap\"";
            assertTrue(x, s.contains("<prov:wasAttributedTo rdf:resource=\"" + agent));
            assertTrue(x, s.contains("<prov:wasAssociatedWith rdf:resource=\"" + agent));
            assertTrue(x, s.contains("<prov:SoftwareAgent rdf:about=\"" + agent));
            assertFalse(x, s.contains("\"#estatwrap"));
        }
    }
}
