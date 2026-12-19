package com.ontologycentral.estatwrap.webapp;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Content negotiation for {@code /}: a {@code GET} or {@code HEAD} whose {@code Accept} ranks
 * Turtle or RDF/XML above HTML gets a {@code 303} to {@code index}; a browser, a bare wildcard
 * or no {@code Accept} gets the landing page. Family convention, as in linked-cdse.
 *
 * <p>A redirect and not a forward, so that the client resolves the relative URIs of the index
 * against the index's own address. The {@code Location} is relative, so no host or context path
 * leaks. {@code /eurostat} without the slash never gets here: Tomcat redirects it first.
 */
public class RootConnegFilter implements Filter {

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (request instanceof HttpServletRequest req && response instanceof HttpServletResponse resp
                && ("GET".equals(req.getMethod()) || "HEAD".equals(req.getMethod()))
                && req.getRequestURI().equals(req.getContextPath() + "/")) {
            resp.addHeader("Vary", "Accept");
            if (prefersRdf(req.getHeader("Accept"))) {
                resp.setStatus(HttpServletResponse.SC_SEE_OTHER);
                resp.setHeader("Location", "index");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    /** Whether a form that {@code /index} has ranks strictly above {@code text/html}. */
    static boolean prefersRdf(String accept) {
        return accept != null
                && Math.max(ServletUtil.q(accept, "text", "turtle"), ServletUtil.q(accept, "application", "rdf+xml"))
                        > ServletUtil.q(accept, "text", "html");
    }
}
