// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.redis.internal;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Minimal RESP2 server on the loopback interface: AUTH, SELECT, CLIENT, PING, PUBLISH, SUBSCRIBE and
 * UNSUBSCRIBE. It is enough to drive Jedis without Docker; real Redis is covered by container tests.
 */
final class RespTestServer implements AutoCloseable {
    final List<List<String>> commands = new CopyOnWriteArrayList<List<String>>();
    private final ServerSocket server;
    private final String user;
    private final String password;
    private final Set<Client> clients = ConcurrentHashMap.newKeySet();

    RespTestServer(String user, String password) throws IOException {
        this.user = user;
        this.password = password;
        this.server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread acceptor = new Thread(this::accept, "resp-test-acceptor");
        acceptor.setDaemon(true);
        acceptor.start();
    }

    int port() {
        return server.getLocalPort();
    }

    /** Drops every connection, as a Redis restart would. */
    void dropConnections() {
        for (Client client : clients) {
            client.close();
        }
    }

    @Override
    public void close() throws IOException {
        server.close();
        dropConnections();
    }

    private void accept() {
        while (!server.isClosed()) {
            try {
                Client client = new Client(server.accept());
                clients.add(client);
                Thread thread = new Thread(client, "resp-test-client");
                thread.setDaemon(true);
                thread.start();
            } catch (IOException closed) {
                return;
            }
        }
    }

    private void publish(String channel, String message) {
        for (Client client : clients) {
            if (client.channels.contains(channel)) {
                client.send(array("message", channel, message));
            }
        }
    }

    private int subscribers(String channel) {
        int count = 0;
        for (Client client : clients) {
            if (client.channels.contains(channel)) {
                count++;
            }
        }
        return count;
    }

    private static byte[] array(String... values) {
        StringBuilder out = new StringBuilder().append('*').append(values.length).append("\r\n");
        for (String value : values) {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            out.append('$').append(bytes.length).append("\r\n").append(value).append("\r\n");
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] subscription(String kind, String channel, int count) {
        String head = new String(array(kind, channel), StandardCharsets.UTF_8).replaceFirst("^\\*2", "*3");
        return (head + ':' + count + "\r\n").getBytes(StandardCharsets.UTF_8);
    }

    private final class Client implements Runnable {
        private final Socket socket;
        private final Set<String> channels = ConcurrentHashMap.newKeySet();
        private boolean authenticated;

        private Client(Socket socket) {
            this.socket = socket;
            this.authenticated = password == null;
        }

        @Override
        public void run() {
            try (InputStream in = new BufferedInputStream(socket.getInputStream())) {
                while (true) {
                    List<String> command = read(in);
                    commands.add(command);
                    handle(command);
                }
            } catch (IOException | RuntimeException closed) {
                close();
            }
        }

        private void handle(List<String> command) {
            String name = command.get(0).toUpperCase(Locale.ROOT);
            if ("AUTH".equals(name)) {
                boolean ok = command.size() == 3 ? command.get(1).equals(user) && command.get(2).equals(password)
                        : command.get(1).equals(password);
                authenticated = ok;
                send(ok ? "+OK\r\n" : "-WRONGPASS invalid username-password pair\r\n");
            } else if (!authenticated) {
                send("-NOAUTH Authentication required.\r\n");
            } else if ("PING".equals(name)) {
                send("+PONG\r\n");
            } else if ("SELECT".equals(name) || "CLIENT".equals(name)) {
                send("+OK\r\n");
            } else if ("PUBLISH".equals(name)) {
                int receivers = subscribers(command.get(1));
                publish(command.get(1), command.get(2));
                send(":" + receivers + "\r\n");
            } else if ("SUBSCRIBE".equals(name)) {
                for (String channel : command.subList(1, command.size())) {
                    channels.add(channel);
                    send(subscription("subscribe", channel, channels.size()));
                }
            } else if ("UNSUBSCRIBE".equals(name)) {
                List<String> names = command.size() > 1 ? command.subList(1, command.size())
                        : new ArrayList<String>(channels);
                for (String channel : names) {
                    channels.remove(channel);
                    send(subscription("unsubscribe", channel, channels.size()));
                }
            } else {
                send("-ERR unknown command '" + command.get(0) + "'\r\n");
            }
        }

        private void send(String text) {
            send(text.getBytes(StandardCharsets.UTF_8));
        }

        private synchronized void send(byte[] bytes) {
            try {
                OutputStream out = socket.getOutputStream();
                out.write(bytes);
                out.flush();
            } catch (IOException broken) {
                close();
            }
        }

        private void close() {
            clients.remove(this);
            try {
                socket.close();
            } catch (IOException ignored) {
                // Already closed.
            }
        }

        private List<String> read(InputStream in) throws IOException {
            String header = line(in);
            if (!header.startsWith("*")) {
                throw new IOException("Inline commands are not supported");
            }
            int count = Integer.parseInt(header.substring(1));
            List<String> parts = new ArrayList<String>(count);
            for (int index = 0; index < count; index++) {
                String size = line(in);
                byte[] value = new byte[Integer.parseInt(size.substring(1))];
                int read = 0;
                while (read < value.length) {
                    int chunk = in.read(value, read, value.length - read);
                    if (chunk < 0) {
                        throw new EOFException();
                    }
                    read += chunk;
                }
                line(in);
                parts.add(new String(value, StandardCharsets.UTF_8));
            }
            return parts;
        }

        private String line(InputStream in) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int previous = -1;
            while (true) {
                int next = in.read();
                if (next < 0) {
                    throw new EOFException();
                }
                if (previous == '\r' && next == '\n') {
                    byte[] bytes = out.toByteArray();
                    return new String(bytes, 0, bytes.length - 1, StandardCharsets.UTF_8);
                }
                out.write(next);
                previous = next;
            }
        }
    }
}
