package it.project.mailserver.server.network;

import com.google.gson.*;
import it.project.mailserver.server.model.ServerModels.*;
import it.project.mailserver.server.repository.MailStore;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.function.Consumer;

public final class SocketServer implements AutoCloseable {
    private final MailStore store;
    private final Consumer<String> log;
    private final Gson gson = new Gson();
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(4, 16, 60, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128));
    private volatile boolean running;
    private ServerSocket listener;
    private Thread acceptThread;
    public SocketServer(MailStore store, Consumer<String> log) { this.store = store; this.log = log; }

    public void start(String host, int port) throws IOException {
        listener = new ServerSocket();
        listener.bind(new InetSocketAddress(host, port));
        running = true;
        acceptThread = new Thread(this::acceptLoop, "mail-accept");
        acceptThread.setDaemon(true); acceptThread.start();
        log.accept("Server avviato su " + host + ":" + port);
    }
    private void acceptLoop() {
        while (running) {
            try {
                Socket client = listener.accept();
                try { workers.execute(() -> handle(client)); }
                catch (RejectedExecutionException e) { client.close(); log.accept("Connessione rifiutata: server occupato"); }
            } catch (IOException e) { if (running) log.accept("Errore accettazione: " + e.getMessage()); }
        }
    }
    private void handle(Socket socket) {
        String peer = socket.getRemoteSocketAddress().toString();
        log.accept("Connessione aperta: " + peer);
        try (socket) {
            socket.setSoTimeout(5000);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            Response response;
            Request request = null;
            try {
                String line = readLineLimited(in, 1_048_576);
                if (line == null) throw new IOException("Richiesta vuota");
                request = gson.fromJson(line, Request.class);
                response = store.execute(request);
            } catch (JsonParseException e) {
                response = Response.error("INVALID_JSON", "JSON non valido");
                log.accept("Errore: JSON non valido ricevuto da " + peer);
            }
            catch (IOException e) { response = Response.error("SERVER_ERROR", "Errore di lettura o salvataggio"); log.accept("Errore: " + e.getMessage()); }

            if (request != null &&
                    ("AUTH".equals(request.operation())
                            || "LOGOUT".equals(request.operation())
                            || "SEND".equals(request.operation())
                            || "MARK_READ".equals(request.operation())
                            || !response.ok())) {

                log.accept(request.operation()
                        + " account=" + request.account()
                        + " esito=" + response.code()
                        + " " + response.message());
            }

            // Log specifico per gestione delle email eliminate
            if (request != null
                    && "DELETE".equals(request.operation())
                    && response.ok()
                    && !response.message().equals("Messaggio eliminato o già assente")) {

                log.accept("DELETE account=" + request.account()
                        + " emailId=" + request.emailId()
                        + " esito=OK Messaggio eliminato dalla casella");

                if (response.message().contains("rimosso dall'archivio centrale")) {
                    log.accept("ARCHIVE_DELETE emailId=" + request.emailId()
                            + " esito=OK Email rimossa definitivamente dall'archivio centrale");
                }
            }

            out.write(gson.toJson(response));
            out.newLine();
            out.flush();

            // Log delle email ricevute dai client
            if (request != null
                    && "FETCH_NEW".equals(request.operation())
                    && response.ok()
                    && response.emails() != null
                    && !response.emails().isEmpty()) {

                log.accept("FETCH_NEW account=" + request.account()
                        + " email restituite=" + response.emails().size());
            }

        } catch (IOException e) { log.accept("Errore connessione " + peer + ": " + e.getMessage()); }
        finally { log.accept("Connessione chiusa: " + peer); }
    }
    private static String readLineLimited(Reader in, int max) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int c; (c = in.read()) != -1;) {
            if (c == '\n') return b.toString();
            if (b.length() >= max) throw new IOException("Richiesta troppo grande");
            b.append((char)c);
        }
        return b.isEmpty() ? null : b.toString();
    }
    @Override public void close() {
        running = false;
        try { if (listener != null) listener.close(); } catch (IOException ignored) {}
        workers.shutdownNow();
    }
}
