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
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.Statement;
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

    /** The statistics wrappers' pattern: templates on the index, every variable described, examples valid. */
    @Test
    public void describesEveryTemplateVariable() throws Exception {
        Model m = parse(IndexServlet.turtle(), ROOT + "index", "TURTLE");
        String hydra = "http://www.w3.org/ns/hydra/core#";
        List<Statement> searches = m.listStatements(null, m.getProperty(hydra + "search"), (RDFNode) null).toList();
        assertEquals(5, searches.size());
        for (Statement s : searches) {
            Resource t = s.getResource();
            // the free-text search is the catalog's, the lookups are the index's
            assertEquals(ROOT + (t.getURI().endsWith("#search-title") ? "index#catalog" : "index"),
                    s.getSubject().getURI());
            Set<String> inTemplate = new TreeSet<>();
            Matcher braces = Pattern.compile("\\{\\??([^}]*)\\}")
                    .matcher(t.getRequiredProperty(m.getProperty(hydra + "template")).getString());
            while (braces.find()) {
                inTemplate.addAll(List.of(braces.group(1).split(",")));
            }
            Set<String> mapped = new TreeSet<>();
            for (Statement ms : t.listProperties(m.getProperty(hydra + "mapping")).toList()) {
                Resource v = ms.getResource();
                String name = v.getRequiredProperty(m.getProperty(hydra + "variable")).getString();
                mapped.add(name);
                v.getRequiredProperty(m.getProperty(hydra + "required")).getBoolean();
                String pattern = v.getRequiredProperty(m.getProperty("http://www.w3.org/ns/shacl#pattern")).getString();
                String example = v.getRequiredProperty(
                        m.getProperty("http://www.w3.org/2004/02/skos/core#example")).getString();
                assertTrue(name + ": " + example, Pattern.compile(pattern).matcher(example).matches());
                assertEquals(name, name.equals("level") ? 0 : 1,
                        v.listProperties(m.getProperty(hydra + "property")).toList().size());
            }
            assertEquals(inTemplate, mapped);
        }
    }

    /** The family's rule: the registry finds the statistics wrappers by the classes listed here. */
    @Test
    public void everyDatasetListsItsClasses() throws Exception {
        Model m = parse(IndexServlet.turtle(), ROOT + "index", "TURTLE");
        String rdf = "http://www.w3.org/1999/02/22-rdf-syntax-ns#", voidNs = "http://rdfs.org/ns/void#";
        List<Resource> datasets = m.listSubjectsWithProperty(m.getProperty(rdf + "type"),
                m.getResource(voidNs + "Dataset")).toList();
        assertEquals(2, datasets.size());
        for (Resource d : datasets) {
            assertTrue(d.toString(), m.contains(d, m.getProperty(voidNs + "class"),
                    m.getResource("http://purl.org/linked-data/cube#Observation")));
        }
    }

    /** Clients find the lookups for observations by what they return. */
    @Test
    public void bothDatabasesReturnObservations() throws Exception {
        Model m = parse(IndexServlet.turtle(), ROOT + "index", "TURTLE");
        String hydra = "http://www.w3.org/ns/hydra/core#";
        for (String search : List.of("search-dataset", "search-comext")) {
            Resource op = m.getResource(ROOT + "index#" + search)
                    .getRequiredProperty(m.getProperty(hydra + "operation")).getResource();
            assertTrue(search, m.contains(op, m.getProperty(hydra + "returns"),
                    m.getResource("http://purl.org/linked-data/cube#Observation")));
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
