package com.qinarabic.commands;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Serves one upload page and receives the files it PUTs. Only URLs that carry the token are answered. */
final class UploadServer implements Closeable {
    interface Store {
        /** Reads the whole body. It throws if the phone disconnects early, and then nothing may be kept. */
        void save(String name, InputStream body) throws IOException;
    }

    private final ServerSocket socket = new ServerSocket(0);
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final String root;
    private final byte[] page;
    private final Store store;

    UploadServer(String token, byte[] page, Store store) throws IOException {
        this.root = "/" + token + "/";
        this.page = page;
        this.store = store;
        pool.execute(this::accept);
    }

    String url(String address) {
        return "http://" + address + ":" + socket.getLocalPort() + root;
    }

    @Override public void close() throws IOException {
        socket.close();
        pool.shutdownNow();
    }

    private void accept() {
        try {
            while (true) {
                Socket client = socket.accept();
                pool.execute(() -> serve(client));
            }
        } catch (IOException | RuntimeException closed) {
            // close() ends the loop this way.
        }
    }

    private void serve(Socket client) {
        try (Socket c = client) {
            c.setSoTimeout(30_000);
            InputStream in = new BufferedInputStream(c.getInputStream());
            String[] request = line(in).split(" ");
            long length = -1;
            for (String header = line(in); !header.isEmpty(); header = line(in)) {
                if (header.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                    length = Long.parseLong(header.substring(15).trim());
                }
            }
            if (request.length < 2 || !request[1].startsWith(root)) {
                reply(c, "404 Not Found", new byte[0]);
            } else if (request[0].equals("GET")) {
                reply(c, "200 OK", page);
            } else if (request[0].equals("PUT") && length >= 0) {
                try {
                    store.save(cleanName(URLDecoder.decode(request[1].substring(root.length()), "UTF-8")),
                            new Body(in, length));
                    reply(c, "200 OK", new byte[0]);
                } catch (IOException | RuntimeException e) {
                    reply(c, "500 Not Saved", String.valueOf(e.getMessage()).getBytes(StandardCharsets.UTF_8));
                }
            } else {
                reply(c, "400 Bad Request", new byte[0]);
            }
        } catch (IOException | RuntimeException e) {
            // The phone went away or sent something that is not HTTP; there is nobody to answer.
        }
    }

    /** The name comes from the network, so it must not be able to leave the download folder. */
    static String cleanName(String name) {
        String clean = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").replaceAll("^[. ]+", "");
        if (clean.length() > 120) clean = clean.substring(clean.length() - 120);
        return clean.isEmpty() ? "file" : clean;
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder line = new StringBuilder();
        for (int b = in.read(); b != '\n'; b = in.read()) {
            if (b < 0) throw new EOFException();
            if (line.length() > 8192) throw new IOException("header too long");
            if (b != '\r') line.append((char) b);
        }
        return line.toString();
    }

    private static void reply(Socket c, String status, byte[] body) throws IOException {
        OutputStream out = c.getOutputStream();
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                + body.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    /** Exactly the announced number of bytes: ends there, and fails if the phone stops earlier. */
    private static final class Body extends FilterInputStream {
        private long left;

        Body(InputStream in, long length) {
            super(in);
            left = length;
        }

        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override public int read(byte[] buffer, int offset, int count) throws IOException {
            if (left == 0) return -1;
            int n = in.read(buffer, offset, (int) Math.min(count, left));
            if (n < 0) throw new EOFException("انقطع الإرسال قبل اكتمال الملف");
            left -= n;
            return n;
        }
    }
}
