package it.project.mailclient.network;

import com.google.gson.*;
import it.project.mailclient.model.Email;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class ServerConnection {
    public record Request(String operation, String account, String cursor,
                          String emailId, List<String> recipients,
                          String subject, String body, String requestId,
                          int limit, String clientId) {}

    public record Response(boolean ok, String code, String message,
                           List<Email> emails, String nextCursor, boolean hasMore,
                           List<String> unreadEmailIds) {}

    public static final class RemoteException extends Exception {
        private final String code;

        public RemoteException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
    private final String host;
    private final int port;
    private final Gson gson = new Gson();
    public ServerConnection(String host, int port) { this.host = host; this.port = port; }
    public Response execute(Request request) throws IOException, RemoteException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
            socket.setSoTimeout(5000);
            try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                    socket.getOutputStream(), StandardCharsets.UTF_8));
                 BufferedReader reader = new BufferedReader(new InputStreamReader(
                         socket.getInputStream(), StandardCharsets.UTF_8))) {
                writer.write(gson.toJson(request)); writer.newLine(); writer.flush();
                String line = reader.readLine();
                if (line == null) throw new IOException("Il server ha chiuso la connessione.");
                Response response;
                try { response = gson.fromJson(line, Response.class); }
                catch (JsonParseException e) { throw new IOException("Risposta JSON non valida.", e); }
                if (response == null) throw new IOException("Risposta vuota.");
                if (!response.ok()) {
                    throw new RemoteException(
                            response.code(),
                            Objects.requireNonNullElse(response.message(), response.code())
                    );
                }
                return response;
            }
        }
    }
}
