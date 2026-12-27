package com.qinarabic.commands;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public class UploadServerTest {
    private final Map<String, byte[]> saved = new ConcurrentHashMap<>();
    private final BlockingQueue<String> failures = new ArrayBlockingQueue<>(1);
    private UploadServer server;

    @Before public void start() throws IOException {
        server = new UploadServer("123456", "page".getBytes(), (name, body) -> {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try {
                for (int b = body.read(); b >= 0; b = body.read()) out.write(b);
            } catch (IOException e) {
                failures.add(name);
                throw e;
            }
            saved.put(name, out.toByteArray());
        });
    }

    @After public void stop() throws IOException {
        server.close();
    }

    @Test public void servesThePageAndStoresAFile() throws Exception {
        String root = server.url("127.0.0.1");
        HttpURLConnection get = (HttpURLConnection) new URL(root).openConnection();
        try (InputStream in = get.getInputStream()) {
            assertEquals("page", new String(in.readAllBytes()));
        }
        byte[] content = new byte[300_000];
        new Random(1).nextBytes(content);
        assertEquals(200, put(root + "%D8%B5%D9%88%D8%B1%D8%A9%201.apk", content));
        assertArrayEquals(content, saved.get("صورة 1.apk"));
    }

    @Test public void refusesAWrongToken() throws Exception {
        assertEquals(404, put(server.url("127.0.0.1").replace("123456", "654321") + "a.apk", new byte[]{1}));
        assertTrue(saved.isEmpty());
    }

    @Test public void doesNotReportAnInterruptedFileAsSaved() throws Exception {
        URI root = URI.create(server.url("127.0.0.1"));
        try (Socket phone = new Socket(root.getHost(), root.getPort())) {
            phone.getOutputStream().write(("PUT " + root.getPath() + "a.apk HTTP/1.1\r\nContent-Length: 100\r\n\r\nabc")
                    .getBytes());
        }
        assertEquals("a.apk", failures.poll(5, TimeUnit.SECONDS));
        assertTrue(saved.isEmpty());
    }

    @Test public void aNameCannotLeaveTheFolder() {
        assertEquals("_.._etc_passwd", UploadServer.cleanName("../../etc/passwd"));
        assertEquals("file", UploadServer.cleanName(".."));
    }

    private static int put(String url, byte[] content) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setRequestMethod("PUT");
        connection.setDoOutput(true);
        connection.setFixedLengthStreamingMode(content.length);
        connection.getOutputStream().write(content);
        return connection.getResponseCode();
    }
}
