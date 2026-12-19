package com.ontologycentral.estatwrap.convert;

import java.io.ByteArrayInputStream;
import java.io.OutputStream;
import java.util.List;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.riot.RDFWriter;
import org.apache.jena.riot.RIOT;

/**
 * Rewrites a stylesheet's RDF/XML as Turtle: the same triples, the wrapper's own URIs still
 * relative ({@code <#ds>}, {@code <../cl/geo#cl-GEO>}), no {@code @base} and no host.
 */
public final class RelativeTurtle {

    /**
     * Stands in for the document's address while the triples are in Jena; never in the output.
     * The directory above the document's own stands for the context path: without it Jena would
     * write {@code <../>} as {@code </>}. Jena climbs one {@code ../} correctly but not two, so
     * this fits documents one level below the root (as {@code /ds/{id}} is), not
     * {@code /comext/cl/{id}}.
     */
    private static final String BASE = "http://estatwrap.invalid/root/dir/doc";

    /** Namespaces of the SDMX input, which the stylesheets declare but no triple uses. */
    private static final List<String> INPUT_PREFIXES = List.of("c", "m", "s", "xsi");

    private RelativeTurtle() {
    }

    /**
     * @param rdfXml a whole RDF/XML document
     * @param out receives UTF-8 Turtle; not closed
     * @throws org.apache.jena.riot.RiotException if the input is not valid RDF/XML
     */
    public static void write(byte[] rdfXml, OutputStream out) {
        Model m = ModelFactory.createDefaultModel();
        RDFParser.create().source(new ByteArrayInputStream(rdfXml)).lang(Lang.RDFXML).base(BASE).parse(m);
        INPUT_PREFIXES.forEach(m::removeNsPrefix);
        RDFWriter.create().source(m).lang(Lang.TURTLE).base(BASE).set(RIOT.symTurtleOmitBase, true).output(out);
    }
}
