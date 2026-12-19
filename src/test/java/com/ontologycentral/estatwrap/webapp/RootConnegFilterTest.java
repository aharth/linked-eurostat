package com.ontologycentral.estatwrap.webapp;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Who is sent from / to /index. */
public class RootConnegFilterTest {

    @Test
    public void onlyAClientThatRanksRdfAboveHtmlIsRedirected() {
        assertTrue(RootConnegFilter.prefersRdf("text/turtle"));
        assertTrue(RootConnegFilter.prefersRdf("application/rdf+xml, text/html;q=0.5"));
        assertFalse(RootConnegFilter.prefersRdf(null));
        assertFalse(RootConnegFilter.prefersRdf("*/*"));
        assertFalse(RootConnegFilter.prefersRdf("text/html, text/turtle"));
        assertFalse(RootConnegFilter.prefersRdf(
                "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"));
    }
}
