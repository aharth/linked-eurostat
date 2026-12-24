package com.ontologycentral.estatwrap.webapp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.ontologycentral.estatwrap.webapp.SearchServlet.Query;
import com.ontologycentral.estatwrap.webapp.SearchServlet.Refusal;
import java.io.StringReader;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.junit.Test;

/** /search over a few titles. No network. */
public class SearchServletTest {

    static final String ROOT = "https://estatwrap.example/x/";
    static final String HYDRA = "http://www.w3.org/ns/hydra/core#";
    static final Map<String, Map<String, String>> TITLES = Map.of(
            "tps00203", Map.of("en", "Unemployment rate", "fr", "Taux de chômage", "de", "Arbeitslosenquote"),
            "une_rt_a", Map.of("en", "Unemployment by sex and age – annual data"),
            "nama_10_gdp", Map.of("en", "GDP and \"main\" components", "de", "BIP"));

    private static int refused(Map<String, String[]> params, String code) {
        Refusal r = assertThrows(Refusal.class, () -> SearchServlet.parse(params));
        assertTrue(r.getMessage(), r.getMessage().startsWith(code));
        return r.status;
    }

    @Test
    public void everyWordInOneLanguageOrTheCode() {
        assertEquals(List.of("tps00203", "une_rt_a"), SearchServlet.find("UNEMPLOY", TITLES));
        assertEquals(List.of("tps00203"), SearchServlet.find("rate unemployment", TITLES));
        assertEquals(List.of("tps00203"), SearchServlet.find("chomage", TITLES));
        assertEquals(List.of("nama_10_gdp"), SearchServlet.find("nama_10_gdp", TITLES));
        assertEquals(List.of(), SearchServlet.find("unemployment chômage", TITLES));
    }

    @Test
    public void refusesWhatItWouldOtherwiseIgnore() throws Exception {
        assertEquals(400, refused(Map.of(), "FILTER_REQUIRED"));
        assertEquals(400, refused(Map.of("q", new String[] {" - "}), "FILTER_REQUIRED"));
        assertEquals(400, refused(Map.of("q", new String[] {"a"}, "lang", new String[] {"en"}), "UNKNOWN_PARAMETER"));
        assertEquals(400, refused(Map.of("q", new String[] {"a", "b"}), "REPEATED_PARAMETER"));
        for (String n : List.of("0", "101", "-1", "x", "99999999999")) {
            assertEquals(400, refused(Map.of("q", new String[] {"a"}, "count", new String[] {n}), "BAD_PARAMETER"));
        }
        assertEquals(new Query("a b", 5, 20), SearchServlet.parse(
                Map.of("q", new String[] {" a b "}, "offset", new String[] {"5"})));
    }

    private static Model answer(Query q) throws Exception {
        String ttl = SearchServlet.turtle(q, SearchServlet.find(q.q(), TITLES), TITLES, Instant.EPOCH);
        assertFalse(ttl, ttl.contains("wunderfacts.com"));
        Model m = ModelFactory.createDefaultModel();
        m.read(new StringReader(ttl), ROOT + "search?q=x", "TURTLE");
        return m;
    }

    @Test
    public void pagesAndNamesTheDatasets() throws Exception {
        Model m = answer(new Query("unemployment", 0, 1));
        var members = m.getResource(ROOT + "search?q=x#members");
        assertEquals(2, members.getProperty(m.getProperty(HYDRA + "totalItems")).getInt());
        assertEquals(ROOT + "da/tps00203#ds",
                members.getProperty(m.getProperty(HYDRA + "member")).getResource().getURI());
        assertTrue(m.contains(m.getResource(ROOT + "da/tps00203#ds"),
                m.getProperty("http://purl.org/dc/terms/title"), m.createLiteral("Taux de chômage", "fr")));
        assertTrue(m.contains(m.getResource(ROOT + "search?q=unemployment&count=1"),
                m.getProperty(HYDRA + "next"), m.getResource(ROOT + "search?q=unemployment&offset=1&count=1")));
        Model last = answer(new Query("unemployment", 1, 1));
        assertFalse(last.contains(null, last.getProperty(HYDRA + "next")));
        assertEquals(404, assertThrows(Refusal.class, () -> answer(new Query("unemployment", 2, 1))).status);
    }

    @Test
    public void nothingFoundIsAnAnswerAndQuotesAreEscaped() throws Exception {
        Model m = answer(new Query("no \"such\\ thing", 0, 20));
        assertTrue(m.containsLiteral(null, m.getProperty(HYDRA + "totalItems"), 0));
        assertTrue(answer(new Query("main gdp", 0, 20)).contains(null, null,
                m.createLiteral("GDP and \"main\" components", "en")));
    }
}
