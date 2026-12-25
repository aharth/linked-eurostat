package com.ontologycentral.estatwrap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** A 500 from upstream is asked again, nothing else is. Against a server of its own on localhost. */
public class RetryTest {

    private HttpServer server;
    private final AtomicInteger asked = new AtomicInteger();
    private volatile int[] answers;

    @Before
    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", x -> {
            int status = answers[Math.min(asked.getAndIncrement(), answers.length - 1)];
            byte[] body = ("answer " + asked.get()).getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(status, body.length);
            x.getResponseBody().write(body);
            x.close();
        });
        server.start();
    }

    @After
    public void stop() {
        server.stop(0);
        UpstreamHealth.reset();
    }

    private String url(int... answers) {
        this.answers = answers;
        asked.set(0);
        return "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort() + "/";
    }

    @Test
    public void asksAgainAfterA500() throws IOException {
        HttpURLConnection conn = HttpClientUtil.connect(url(500, 500, 200));
        assertEquals(200, conn.getResponseCode());
        assertEquals("answer 3", new String(conn.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        assertEquals(3, asked.get());
        assertEquals("ok", UpstreamHealth.get(UpstreamHealth.SELF).state());
    }

    @Test
    public void givesUpAfterTheThirdAndKeepsItsReason() throws IOException {
        HttpURLConnection conn = HttpClientUtil.connect(url(500));
        assertEquals(500, conn.getResponseCode());
        assertEquals("answer 3", new String(conn.getErrorStream().readAllBytes(), StandardCharsets.UTF_8));
        assertEquals(3, asked.get());
        assertEquals(3, UpstreamHealth.get(UpstreamHealth.SELF).failuresInRow());
    }

    @Test
    public void takesAnyOtherStatusAsTheAnswer() throws IOException {
        for (int status : new int[] {200, 400, 404, 429, 503}) {
            assertEquals(status, HttpClientUtil.connect(url(status, 200)).getResponseCode());
            assertEquals(1, asked.get());
        }
        assertThrows(IOException.class, () -> HttpClientUtil.connectOk(url(404)));
    }
}
