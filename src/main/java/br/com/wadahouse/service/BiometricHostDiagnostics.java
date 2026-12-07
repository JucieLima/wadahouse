package br.com.wadahouse.service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/** OS metadata only; does not initialize or change any service/device. */
public final class BiometricHostDiagnostics {
    private BiometricHostDiagnostics(){}
    public static String services(){
        if(!System.getProperty("os.name").startsWith("Windows"))return "BioUSB: consulta disponível no Windows.";
        try{
            String script="[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);$s=@(Get-CimInstance Win32_Service | Where-Object {$_.Name -match 'BioUSB|iDBio' -or $_.DisplayName -match 'BioUSB|iDBio'});if($s.Count -eq 0){'BioUSB/iDBio: serviço não encontrado (informativo).'}else{$s | ForEach-Object { 'Serviço '+$_.Name+': '+$_.State }}";
            var process=new ProcessBuilder(Path.of(System.getenv("SystemRoot"),"System32/WindowsPowerShell/v1.0/powershell.exe").toString(),"-NoProfile","-NonInteractive","-Command",script).redirectErrorStream(true).start();
            String text=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);if(process.waitFor()!=0)return "BioUSB/iDBio: consulta não disponível nesta conta Windows.";return text.strip();
        }catch(Exception e){return "BioUSB/iDBio: não foi possível consultar o estado. Nenhum serviço foi modificado.";}
    }
}
