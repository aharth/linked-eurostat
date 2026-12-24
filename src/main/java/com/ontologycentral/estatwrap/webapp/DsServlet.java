package com.ontologycentral.estatwrap.webapp;

import com.ontologycentral.estatwrap.HttpClientUtil;
import com.ontologycentral.estatwrap.UrlBuilder;
import com.ontologycentral.estatwrap.convert.Ds;
import com.ontologycentral.estatwrap.convert.RelativeTurtle;
import com.ontologycentral.estatwrap.convert.ToC;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;
import java.util.logging.Logger;
import javax.xml.transform.Templates;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;

@SuppressWarnings("serial")
public class DsServlet extends HttpServlet {
    Logger _log = Logger.getLogger(this.getClass().getName());

    public void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        OutputStream os = resp.getOutputStream();

        String id = req.getRequestURI();
        int dsIndex = id.indexOf("/ds/");
        if (dsIndex == -1) {
            ServletUtil.sendError(resp, HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        id = id.substring(dsIndex + "/ds/".length());

        String urlString = UrlBuilder.buildDataStructureUrl(id);
        URL url = new URL(urlString);

        ServletContext ctx = getServletContext();
        Templates templates = (Templates) ctx.getAttribute(Listener.DS_T);

        boolean turtle = ServletUtil.prefersTurtle(req.getHeader("Accept"));
        resp.setContentType(turtle ? "text/turtle;charset=utf-8" : "application/rdf+xml");
        resp.addHeader("Vary", "Accept");
        // 1 day
        resp.setHeader("Cache-Control", "max-age=86400");

        try {
            Ds ds = new Ds();
            Transformer transformer = templates.newTransformer();
            @SuppressWarnings("unchecked")
            Map<String, Map<String, String>> titles =
                    (Map<String, Map<String, String>>) ctx.getAttribute(Listener.TITLES);
            ToC.of(titles, id).forEach((language, title) -> transformer.setParameter("title-" + language, title));

            HttpURLConnection conn = HttpClientUtil.createConnection(urlString);

            int responseCode = HttpClientUtil.respond(conn);
            if (responseCode != 200) {
                ServletUtil.sendError(resp, responseCode);
                return;
            }

            InputStream is = HttpClientUtil.getInputStream(conn);
            String encoding = HttpClientUtil.getEncoding(conn, "UTF-8");

            BufferedReader in = new BufferedReader(new InputStreamReader(is, encoding));

            if (turtle) {
                // rewritten only once the conversion is complete, so a failure is still a 500
                ByteArrayOutputStream rdfXml = new ByteArrayOutputStream();
                ds.convert(in, rdfXml, transformer);
                RelativeTurtle.write(rdfXml.toByteArray(), os);
            } else {
                ds.convert(in, os, transformer);
            }
        } catch (TransformerException e) {
            e.printStackTrace();
            ServletUtil.sendError(resp, 500, e.getMessage());
            return;
        } catch (IOException e) {
            ServletUtil.sendError(resp, 500, "Error processing data structure for " + id + ": " + e.getMessage());
            e.printStackTrace();
            return;
        } catch (RuntimeException e) {
            ServletUtil.sendError(resp, 500, "Error processing data structure for " + id + ": " + e.getMessage());
            e.printStackTrace();
            return;
        }

        os.close();
    }
}