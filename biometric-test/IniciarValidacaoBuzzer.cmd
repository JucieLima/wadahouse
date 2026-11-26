@echo off
setlocal
cd /d "%~dp0.."
if not exist "biometric-test\private-backups\validation-final-buzzer-20261126\wadahouse.db" (
  echo Banco isolado de validacao nao encontrado. Nao iniciar pelo banco normal.
  pause
  exit /b 1
)
set "VALIDATION_JAVA=java"
if defined JAVA_HOME set "VALIDATION_JAVA=%JAVA_HOME%\bin\java.exe"
echo WadaHouse experimental - banco isolado de validacao.
echo Nao abrir outra instancia durante o ensaio.
"%VALIDATION_JAVA%" -jar "target\wadahouse-0.1.0-SNAPSHOT.jar" "--wadahouse.data-dir=%CD%\biometric-test\private-backups\validation-final-buzzer-20261126" "--logging.file.name=%CD%\target\phase445-final-buzzer-operator.log" --logging.level.br.com.wadahouse.service.biometric.controlid=DEBUG
if errorlevel 1 pause
