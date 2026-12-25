package com.ontologycentral.estatwrap;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.logging.Logger;
import java.util.zip.GZIPInputStream;

/**
 * Shared HTTP client utilities for Eurostat SDMX API access.
 */
public final class HttpClientUtil {

    private static final Logger LOG = Logger.getLogger(HttpClientUtil.class.getName());

    /** The pauses before asking Eurostat again after a 500, in milliseconds; one retry each. */
    static final long[] RETRY_PAUSES = {500, 1000};

    /**
     * Creates an HTTP connection with standard Eurostat API settings.
     *
     * @param url the URL to connect to
     * @return configured HttpURLConnection
     * @throws IOException if connection creation fails
     */
    public static HttpURLConnection createConnection(String url) throws IOException {
        return createConnection(url, ApiConstants.DEFAULT_CONNECT_TIMEOUT, ApiConstants.DEFAULT_READ_TIMEOUT);
    }

    /**
     * Creates an HTTP connection with custom timeout settings.
     *
     * @param url the URL to connect to
     * @param connectTimeout connection timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @return configured HttpURLConnection
     * @throws IOException if connection creation fails
     */
    public static HttpURLConnection createConnection(String url, int connectTimeout, int readTimeout) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(connectTimeout);
        conn.setReadTimeout(readTimeout);
        conn.setUseCaches(true);
        conn.setRequestProperty("User-Agent", BuildInfo.getUserAgent());
        return conn;
    }

    /**
     * Gets appropriate InputStream handling GZIP compression automatically.
     *
     * @param connection the HTTP connection
     * @return InputStream (possibly wrapped with GZIPInputStream)
     * @throws IOException if stream creation fails
     */
    public static InputStream getInputStream(HttpURLConnection connection) throws IOException {
        String url = connection.getURL().toString();
        InputStream is = connection.getInputStream();

        if (url.contains("compressed=true") || url.contains("compress=true")) {
            return new GZIPInputStream(is);
        }
        return is;
    }

    /**
     * Extracts character encoding from HTTP Content-Type header.
     *
     * @param connection the HTTP connection
     * @param defaultEncoding default encoding if none specified
     * @return character encoding name
     */
    public static String getEncoding(HttpURLConnection connection, String defaultEncoding) {
        String contentType = connection.getContentType();
        if (contentType != null && contentType.contains("charset=")) {
            String encoding = contentType.substring(contentType.indexOf("charset=") + 8);
            if (encoding.contains(";")) {
                encoding = encoding.substring(0, encoding.indexOf(";"));
            }
            return encoding;
        }
        return defaultEncoding;
    }

    /**
     * Sends the request and returns the status, recording the outcome in {@link UpstreamHealth}
     * for {@code /status}. {@link #connect} calls it for every request to Eurostat.
     * A failure is an exception (timeout, refused connection), a 5xx or a 429; any other status,
     * a 400 for a bad filter or a 404 for an unknown dataset included, means upstream answered.
     * A failure while streaming the body afterwards is not recorded: it cannot be told apart
     * from the client hanging up.
     *
     * @param connection the configured HTTP connection
     * @return the HTTP status code
     * @throws IOException if no response arrived (recorded, then rethrown)
     */
    public static int respond(HttpURLConnection connection) throws IOException {
        String url = connection.getURL().toString();
        int code;
        try {
            code = connection.getResponseCode();
        } catch (IOException | RuntimeException e) {
            UpstreamHealth.failure(url, e);
            throw e;
        }
        if (code >= 500 || code == 429) {
            UpstreamHealth.failure(url, new IOException("HTTP " + code + " " + connection.getResponseMessage()));
        } else {
            UpstreamHealth.success(url);
        }
        return code;
    }

    /**
     * Asks Eurostat for {@code url}, up to twice more when it answers 500: its API does so now
     * and then for a request it answers a moment later (4 of 15 requests on 2026-12-24). Every
     * failed attempt is logged and recorded ({@link #respond}). No other status and no exception
     * is retried: a 400 or 404 is the answer, and a timeout has already cost its time.
     *
     * @param url the URL to fetch from Eurostat
     * @return the answered connection, whatever its status; read it with {@code getResponseCode()}
     * @throws IOException if no response arrived
     */
    public static HttpURLConnection connect(String url) throws IOException {
        for (int attempt = 0; ; attempt++) {
            HttpURLConnection conn = createConnection(url);
            if (respond(conn) != HttpURLConnection.HTTP_INTERNAL_ERROR) {
                return conn;
            }
            String failed = "HTTP 500 from " + url + ", attempt " + (attempt + 1) + " of " + (RETRY_PAUSES.length + 1);
            if (attempt == RETRY_PAUSES.length) {
                LOG.warning(failed + "; giving up");
                return conn;
            }
            LOG.warning(failed + "; asking again in " + RETRY_PAUSES[attempt] + " ms");
            try {
                Thread.sleep(RETRY_PAUSES[attempt]);
            } catch (InterruptedException e) {
                LOG.warning("interrupted before asking again: " + e);
                Thread.currentThread().interrupt();
                return conn;
            }
            conn.disconnect();
        }
    }

    /** {@link #connect}, with an exception for any status but 200. */
    public static HttpURLConnection connectOk(String url) throws IOException {
        HttpURLConnection conn = connect(url);
        if (conn.getResponseCode() != 200) {
            throw new IOException("HTTP " + conn.getResponseCode() + " from " + url + ": " + conn.getResponseMessage());
        }
        return conn;
    }

    /**
     * Checks HTTP response code and throws IOException for non-200 responses.
     *
     * @param connection the HTTP connection to check
     * @param context descriptive context for error messages
     * @throws IOException if response code is not 200
     */
    public static void checkResponseCode(HttpURLConnection connection, String context) throws IOException {
        int responseCode = respond(connection);
        if (responseCode != 200) {
            throw new IOException("HTTP " + responseCode + " from " + context + ": " + connection.getResponseMessage());
        }
    }

    private HttpClientUtil() {
        // Utility class
    }
}