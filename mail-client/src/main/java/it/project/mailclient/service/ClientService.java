package it.project.mailclient.service;

import it.project.mailclient.model.*;
import it.project.mailclient.network.ServerConnection;
import it.project.mailclient.network.ServerConnection.*;
import javafx.application.Platform;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

public final class ClientService implements AutoCloseable {
    private final InboxModel model;
    private final ServerConnection connection;
    private final ExecutorService operations = Executors.newFixedThreadPool(3);
    private final ScheduledExecutorService polling = Executors.newSingleThreadScheduledExecutor();
    private final Consumer<String> error;
    private final IntConsumer arrival;
    private volatile boolean closed;
    private ScheduledFuture<?> pollTask;
    public ClientService(InboxModel model, ServerConnection connection,
                         Consumer<String> error, IntConsumer arrival) {
        this.model = model; this.connection = connection;
        this.error = error; this.arrival = arrival;
    }
    private Request request(String op, String account, String cursor, String id,
                            List<String> recipients, String subject, String body, String requestId) {
        return new Request(op, account, cursor, id, recipients, subject, body, requestId, 100);
    }
    private void fx(Runnable action) {
        if (!closed) Platform.runLater(() -> { if (!closed) action.run(); });
    }
    private void perform(Request request, Consumer<Response> success, Runnable finish) {
        operations.execute(() -> {
            try {
                Response response = connection.execute(request);
                fx(() -> { model.connectedProperty().set(true); success.accept(response); });
            } catch (RemoteException e) {
                fx(() -> { model.connectedProperty().set(true); error.accept(e.getMessage()); });
            } catch (IOException e) {
                fx(() -> { model.connectedProperty().set(false);
                    error.accept("Server non raggiungibile. " + e.getMessage()); });
            } finally { fx(finish); }
        });
    }
    public void login(String account, Runnable success, Runnable finish) {
        perform(request("AUTH", account, null, null, null, null, null, null), r -> {
            model.login(account); success.run();
            //ogni 3 secondi dall'ultima sincronizzazione ne avvia una nuova
            pollTask = polling.scheduleWithFixedDelay(this::sync, 0, 3, TimeUnit.SECONDS);
        }, finish);
    }
    public void send(List<String> recipients, String subject, String body,
                     String requestId, Runnable success, Runnable finish) {
        perform(request("SEND", model.account(), null, null, recipients, subject, body, requestId),
                r -> success.run(), finish);
    }
    public void delete(String id, Runnable finish) {
        perform(request("DELETE", model.account(), null, id, null, null, null, null),
                r -> model.remove(id), finish);
    }
    private void sync() {
        if (closed) return;
        // Leggi lo stato sul thread FX, senza condividere proprietà non thread-safe.
        CompletableFuture<String[]> snapshot = new CompletableFuture<>();
        fx(() -> snapshot.complete(new String[]{model.account(), model.cursor()}));
        try {
            String[] state = snapshot.get(6, TimeUnit.SECONDS);
            //richiede nuove email tramite "FETCH_NEW"
            Response response = connection.execute(request("FETCH_NEW", state[0], state[1],
                    null, null, null, null, null));
            if (response.emails() == null || response.nextCursor() == null)
                throw new IOException("Risposta di sincronizzazione incompleta.");
            CompletableFuture<Void> applied = new CompletableFuture<>();
            fx(() -> {
                try {
                    model.connectedProperty().set(true);
                    int count = model.merge(response.emails(), response.nextCursor());
                    if (count > 0) arrival.accept(count);
                    applied.complete(null);
                } catch (Exception e) { applied.completeExceptionally(e); }
            });
            applied.get(6, TimeUnit.SECONDS);
        } catch (RemoteException e) {
            fx(() -> { model.connectedProperty().set(true); error.accept(e.getMessage()); });
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        catch (Exception e) {
            fx(() -> {
                boolean wasConnected = model.connectedProperty().get();
                model.connectedProperty().set(false);
                if (wasConnected) error.accept("Connessione persa. Riconnessione automatica in corso.");
            });
        }
    }
    @Override public void close() {
        closed = true;
        if (pollTask != null) pollTask.cancel(true);
        polling.shutdownNow(); operations.shutdownNow();
    }
}

