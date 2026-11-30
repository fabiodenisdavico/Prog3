@echo off
REM Avvia tre mail client in tre JVM distinte (dopo `mvn package`).
setlocal

set HOST=%MAIL_HOST%
if "%HOST%"=="" set HOST=127.0.0.1
set PORT=%MAIL_PORT%
if "%PORT%"=="" set PORT=4445

set JAR=target\mail-client-1.0.jar
set DEPS=target\dependency\*

if not exist "%JAR%" (
  echo Jar non trovato: esegui prima  mvn package  e controlla il nome in pom.xml
  exit /b 1
)

echo Avvio tre client verso %HOST%:%PORT% ...
start "" java -Dmail.host=%HOST% -Dmail.port=%PORT% -cp "%JAR%;%DEPS%" it.universita.maillab.client.ClientApplication
start "" java -Dmail.host=%HOST% -Dmail.port=%PORT% -cp "%JAR%;%DEPS%" it.universita.maillab.client.ClientApplication
start "" java -Dmail.host=%HOST% -Dmail.port=%PORT% -cp "%JAR%;%DEPS%" it.universita.maillab.client.ClientApplication

endlocal