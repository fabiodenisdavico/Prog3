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
    private final String clientId = UUID.randomUUID().toString();
    private final ExecutorService operations = Executors.newFixedThreadPool(3);
    private final ScheduledExecutorService polling = Executors.newSingleThreadScheduledExecutor();
    private final Consumer<String> error;
    private final IntConsumer arrival;
    private volatile boolean closed;
    private volatile ScheduledFuture<?> pollTask; // riferimento viene utilizzato da più thread
    private boolean initialSyncCompleted;

    public ClientService(InboxModel model, ServerConnection connection,
                         Consumer<String> error, IntConsumer arrival) {
        this.model = model; this.connection = connection;
        this.error = error; this.arrival = arrival;
    }
    private Request request(String op, String account, String cursor, String id,
                            List<String> recipients, String subject, String body, String requestId) {
        return new Request(op, account, cursor, id, recipients, subject, body,
                requestId, 100, clientId);
    }
    private void fx(Runnable action) {
        if (!closed) Platform.runLater(() -> { if (!closed) action.run(); });
    }

    private void stopPolling() {
        if (pollTask != null) {
            pollTask.cancel(false);
            pollTask = null;
        }
    }

    private void perform(Request request, Consumer<Response> success, Runnable finish) {
        operations.execute(() -> {
            try {
                Response response = connection.execute(request);
                fx(() -> { model.connectedProperty().set(true); success.accept(response); });
            } catch (RemoteException e) {
                if ("INVALID_SESSION".equals(e.code())) {
                    stopPolling();
                }
                fx(() -> { model.connectedProperty().set(true); error.accept(e.getMessage()); });
            } catch (IOException e) {
                fx(() -> { model.connectedProperty().set(false);
                    error.accept("Server non raggiungibile. " + e.getMessage()); });
            } finally { fx(finish); }
        });
    }
    public void login(String account, Runnable success, Runnable finish) {
        perform(request("AUTH", account, null, null, null, null, null, null), r -> {
            model.login(account);
            initialSyncCompleted = false;
            success.run();
            pollTask = polling.scheduleWithFixedDelay(this::sync, 0, 3, TimeUnit.SECONDS);
        }, finish);
    }

    public void logout(Runnable success, Runnable finish) {
        String account = model.account();

        // Interrompo le sincronizzazioni periodiche.
        if (pollTask != null) {
            pollTask.cancel(false);
            pollTask = null;
        }

        polling.execute(() -> {
            try {
                connection.execute(request(
                        "LOGOUT", account, null, null,
                        null, null, null, null
                ));

                fx(() -> {
                    model.connectedProperty().set(true);
                    model.logout();
                    initialSyncCompleted = false;
                    success.run();
                });

            } catch (RemoteException e) {
                if ("INVALID_SESSION".equals(e.code())) {
                    stopPolling();
                }
                fx(() -> {
                    model.connectedProperty().set(true);
                    error.accept(e.getMessage());
                });

            } catch (IOException e) {
                fx(() -> {
                    model.connectedProperty().set(false);
                    error.accept("Server non raggiungibile. " + e.getMessage());
                });

            } finally {
                fx(finish);
            }
        });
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

    // serializza le operazioni che aggiornano informazioni strettamente correlate, in modo da eseguirle una per volta
    public void markRead(String id, Runnable finish) {
        String account = model.account();

        polling.execute(() -> {
            try {
                connection.execute(request("MARK_READ", account, null, id,
                        null, null, null, null));

                fx(() -> {
                    model.connectedProperty().set(true);
                    model.markAsRead(id);
                });

            } catch (RemoteException e) {
                if ("INVALID_SESSION".equals(e.code())) {
                    stopPolling();
                }
                fx(() -> {
                    model.connectedProperty().set(true);
                    error.accept(e.getMessage());
                });

            } catch (IOException e) {
                fx(() -> {
                    model.connectedProperty().set(false);
                    error.accept("Server non raggiungibile. " + e.getMessage());
                });

            } finally {
                fx(finish);
            }
        });
    }

    private void sync() {

        if (closed) return;

        // leggo account e cursore sul thread JavaFX
        CompletableFuture<String[]> snapshot = new CompletableFuture<>();

        fx(() -> snapshot.complete(
                new String[]{model.account(), model.cursor()}
        ));

        try {
            String[] state = snapshot.get(6, TimeUnit.SECONDS);

            String account = state[0];
            String cursor = state[1];

            // verifico se sto ancora effettuando il caricamento iniziale
            boolean initialLoad = !initialSyncCompleted;

            // recupero tutti i blocchi disponibili
            while (!closed) {

                Response response = connection.execute(
                        request("FETCH_NEW", account, cursor,
                                null, null, null, null, null)
                );

                // verifico che la risposta contenga tutti i dati necessari
                if (response.emails() == null ||
                        response.nextCursor() == null ||
                        response.unreadEmailIds() == null) {

                    throw new IOException("Risposta di sincronizzazione incompleta.");
                }

                CompletableFuture<Integer> applied = new CompletableFuture<>();

                fx(() -> {
                    try {
                        model.connectedProperty().set(true);

                        int count = model.merge(
                                response.emails(),
                                response.nextCursor(),
                                response.unreadEmailIds()
                        );

                        applied.complete(count);

                    } catch (Exception e) {
                        applied.completeExceptionally(e);
                    }
                });

                // attendo che il Model venga aggiornato sul thread JavaFX
                int count = applied.get(6, TimeUnit.SECONDS);

                // le notifiche sono attive soltanto dopo il caricamento iniziale
                if (!initialLoad && count > 0) {
                    fx(() -> arrival.accept(count));
                }

                // se non ci sono altri blocchi, la sincronizzazione è terminata
                if (!response.hasMore()) {
                    break;
                }

                // controllo che il cursore sia effettivamente avanzato
                if (response.nextCursor().equals(cursor)) {
                    throw new IOException(
                            "Sincronizzazione interrotta: il cursore non avanza."
                    );
                }

                // preparo la richiesta successiva
                cursor = response.nextCursor();
            }

            // il caricamento iniziale è terminato correttamente
            if (initialLoad) {
                initialSyncCompleted = true;
            }

        } catch (RemoteException e) {
            if ("INVALID_SESSION".equals(e.code())) {
                stopPolling();
            }
            fx(() -> {
                model.connectedProperty().set(true);
                error.accept(e.getMessage());
            });

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();

        } catch (Exception e) {

            fx(() -> {
                boolean wasConnected = model.connectedProperty().get();

                model.connectedProperty().set(false);

                if (wasConnected) {
                    error.accept(
                            "Connessione persa. Riconnessione automatica in corso."
                    );
                }
            });
        }
    }

    @Override public void close() {
        closed = true;
        if (pollTask != null) pollTask.cancel(true);
        polling.shutdownNow(); operations.shutdownNow();
    }
}

