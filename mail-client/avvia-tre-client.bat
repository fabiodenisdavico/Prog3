@echo off
setlocal

REM Entra nella cartella del progetto client
cd /d "%~dp0"

REM Configurazione temporanea del JDK
set "JAVA_HOME=C:\Program Files\Java\jdk-27.0.1.1"
set "PATH=%JAVA_HOME%\bin;%PATH%"

REM Verifica che Maven Wrapper sia presente
if not exist "mvnw.cmd" (
    echo ERRORE: mvnw.cmd non trovato.
    pause
    exit /b 1
)

REM Compila il progetto una sola volta
echo Compilazione del progetto...
call mvnw.cmd -DskipTests compile

if errorlevel 1 (
    echo ERRORE durante la compilazione.
    pause
    exit /b 1
)

REM Avvia tre client in processi separati
echo Avvio dei tre client...

start "Mail Client 1" cmd /min /k "call mvnw.cmd javafx:run"
start "Mail Client 2" cmd /min /k "call mvnw.cmd javafx:run"
start "Mail Client 3" cmd /min /k "call mvnw.cmd javafx:run"

echo I tre client sono stati avviati.

endlocal