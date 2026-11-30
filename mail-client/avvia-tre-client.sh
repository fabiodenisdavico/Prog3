#!/usr/bin/env bash
# Avvia tre mail client in tre JVM distinte (dopo `mvn package`).
# Ogni client è un processo separato, come richiesto dalla consegna.
set -euo pipefail

HOST="${MAIL_HOST:-127.0.0.1}"
PORT="${MAIL_PORT:-4445}"

# Percorso del jar generato da Maven; adattalo al tuo groupId/versione.
JAR="target/mail-client-1.0.jar"
DEPENDENCIES="target/dependency"
JAVAFX_MODS="" # se usi un JDK senza JavaFX, indica qui --module-path

if [[ ! -f "$JAR" ]]; then
  echo "Jar non trovato: esegui prima  mvn package  e controlla il nome in pom.xml"
  exit 1
fi

echo "Avvio tre client verso $HOST:$PORT ..."
for N in 1 2 3; do
  java -Dmail.host="$HOST" -Dmail.port="$PORT" -cp "$JAR:$DEPENDENCIES/*" \
       it.universita.maillab.client.ClientApplication &
done

wait