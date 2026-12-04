@echo off
setlocal
if "%~1"=="" (
    echo Informe o caminho de vcvars64.bat instalado. Nenhuma ferramenta sera instalada.
    exit /b 1
)
call "%~1"
if errorlevel 1 exit /b 1
cmake -S "%~dp0." -B "%~dp0..\..\target\idbio-native" -G "NMake Makefiles" -DCMAKE_BUILD_TYPE=Release
if errorlevel 1 exit /b 1
cmake --build "%~dp0..\..\target\idbio-native"
exit /b %errorlevel%
