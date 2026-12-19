package com.ontologycentral.estatwrap.webapp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.ontologycentral.estatwrap.webapp.RoutesServlet.Route;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.jena.atlas.json.JSON;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.junit.Test;
import org.w3c.dom.Element;

/** /routes against the committed web.xml. No network. */
public class RoutesServletTest {

    private static List<String> patterns() throws Exception {
        var mappings = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new File("src/main/webapp/WEB-INF/web.xml")).getElementsByTagName("servlet-mapping");
        List<String> out = new ArrayList<>(List.of("/", "*.jsp"));
        for (int i = 0; i < mappings.getLength(); i++) {
            var urls = ((Element) mappings.item(i)).getElementsByTagName("url-pattern");
            for (int j = 0; j < urls.getLength(); j++) {
                out.add(urls.item(j).getTextContent().trim());
            }
        }
        return out;
    }

    private static Route route(String name) throws Exception {
        return RoutesServlet.routes(patterns()).stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    public void everyMappedRouteIsDescribed() throws Exception {
        List<Route> routes = RoutesServlet.routes(patterns());
        assertTrue(routes.size() > 15);
        for (Route r : routes) {
            assertFalse("add " + r.name() + " to RoutesServlet.ABOUT", r.types().isEmpty());
        }
    }

    @Test
    public void pathsAndFormatsAreOnesThatAnswer() throws Exception {
        assertEquals("toc.html", route("toc").path());
        assertEquals(Set.of("html", "rdf"), route("toc").formats());
        assertEquals("feed.rdf", route("feed").path());
        assertEquals("index", route("index").path());
        assertEquals("da/{id}", route("da").path());
        assertTrue(route("da").formats().isEmpty());
        assertTrue(route("comext/da").params().contains("reporter"));
    }

    @Test
    public void bothFormsParseAndNameNoHost() throws Exception {
        List<Route> routes = RoutesServlet.routes(patterns());
        assertEquals(routes.size(), JSON.parse(RoutesServlet.json(routes)).get("routes").getAsArray().size());
        String ttl = RoutesServlet.turtle(routes);
        Model a = parse(ttl, "https://estatwrap.example/x/routes");
        assertTrue(a.isIsomorphicWith(parse(ttl, "https://estatwrap.example/x/routes.ttl")));
        assertEquals(routes.size(), a.listSubjectsWithProperty(
                a.getProperty("http://www.w3.org/ns/dcat#endpointURL")).toList().size());
        assertFalse(ttl, ttl.contains("wunderfacts.com"));
        // every term of our own that is used is defined, and no route has a term's name
        a.listStatements().forEach(s -> {
            String p = s.getPredicate().getURI();
            assertTrue(p, !p.startsWith("https://estatwrap.example/") || s.getModel().contains(s.getPredicate(),
                    org.apache.jena.vocabulary.RDF.type, org.apache.jena.vocabulary.RDF.Property));
        });
        routes.forEach(r -> assertFalse(r.name(), RoutesServlet.TERMS.containsKey(r.name())));
    }

    private static Model parse(String ttl, String base) {
        Model m = ModelFactory.createDefaultModel();
        m.read(new ByteArrayInputStream(ttl.getBytes(StandardCharsets.UTF_8)), base, "TURTLE");
        return m;
    }

    @Test
    public void negotiates() {
        assertEquals("json", RoutesServlet.suffix("/routes", null));
        assertEquals("json", RoutesServlet.suffix("/routes", "*/*"));
        assertEquals("ttl", RoutesServlet.suffix("/routes", "text/turtle, application/json;q=0.5"));
        assertEquals("ttl", RoutesServlet.suffix("/routes.ttl", "application/json"));
        assertNull(RoutesServlet.suffix("/routes", "text/html"));
    }
}
