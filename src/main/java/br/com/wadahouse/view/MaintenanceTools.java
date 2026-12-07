package br.com.wadahouse.view;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Launches only the installed maintenance entrypoints; never a shell assembled from user input. */
public final class MaintenanceTools {
    private MaintenanceTools(){}
    public static Path app(){return Path.of(System.getProperty("wadahouse.install.app","packaging")).toAbsolutePath().normalize();}
    private static String powershell(){return Path.of(System.getenv("SystemRoot"),"System32/WindowsPowerShell/v1.0/powershell.exe").toString();}
    public static String account()throws Exception {
        var process=new ProcessBuilder(powershell(),"-NoProfile","-NonInteractive","-Command","[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);[Security.Principal.WindowsIdentity]::GetCurrent().Name").redirectErrorStream(true).start();
        String name=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8).strip();if(process.waitFor()!=0||name.isBlank()||name.contains("\n"))throw new IOException("Conta Windows não confirmada.");return name;
    }
    public static String installSdk(Path source,boolean archive)throws Exception {
        var validated=new ProcessBuilder(powershell(),"-NoProfile","-File",app().resolve("Enable-BiometricSdk.ps1").toString(),archive?"-SdkArchive":"-SdkDirectory",source.toAbsolutePath().toString(),"-ConfirmLicensedLocalUse","-ValidateOnly").redirectErrorStream(true).start();
        validated.getInputStream().transferTo(OutputStream.nullOutputStream());if(validated.waitFor()!=0)throw new IllegalArgumentException("SDK incompatível. Selecione a pasta ou o ZIP oficial da versão 1.7.0 x64; nenhum componente foi instalado.");
        return elevated(archive?"SdkArchive":"SdkDirectory",source,"");
    }
    public static String repairPermissions(Path root)throws Exception {return elevated("Permissions",root,account());}
    private static String elevated(String action,Path path,String account)throws Exception {
        var command=new ArrayList<>(List.of(powershell(),"-NoProfile","-File",app().resolve("Start-Maintenance.ps1").toString(),"-Action",action,"-Path",path.toAbsolutePath().toString()));
        if(!account.isBlank())command.addAll(List.of("-WindowsAccount",account));
        var process=new ProcessBuilder(command).redirectErrorStream(true).start();process.getInputStream().transferTo(OutputStream.nullOutputStream());
        if(process.waitFor()!=0)throw new IllegalStateException("Manutenção não concluída ou elevação cancelada. Para permissões, feche o aplicativo e use o botão da tela de contingência. Os arquivos existentes foram preservados.");
        return "Manutenção concluída. Abra novamente o WadaHouse sem elevação.";
    }
    public static void restart(Path root)throws IOException {
        Path helper=app().resolve("Restart-WadaHouse.ps1");if(!Files.isRegularFile(helper))throw new IOException("Assistente instalado indisponível.");
        new ProcessBuilder(powershell(),"-NoProfile","-NonInteractive","-File",helper.toString(),"-DataDirectory",root.toString(),"-WaitForPid",Long.toString(ProcessHandle.current().pid())).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }
    public static void recovery(Path root,Path backup)throws Exception {
        var command=new ArrayList<String>();command.add(Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").startsWith("Windows")?"javaw.exe":"java").toString());
        Path bootstrap=app().resolve("wadahouse-bootstrap.jar");
        if(Files.isRegularFile(bootstrap))command.addAll(List.of("-Dloader.main=br.com.wadahouse.RecoveryLauncher","-cp",bootstrap.toString(),"br.com.wadahouse.bootstrap.DistributionBootstrap"));
        else{
            String location=br.com.wadahouse.RecoveryLauncher.class.getProtectionDomain().getCodeSource().getLocation().toString();
            if(location.startsWith("jar:nested:")&&location.contains(".jar")){
                String jar=location.substring("jar:nested:".length(),location.indexOf(".jar")+4);
                command.addAll(List.of("-Dloader.main=br.com.wadahouse.RecoveryLauncher","-cp",Path.of(java.net.URI.create("file:"+jar)).toString(),"org.springframework.boot.loader.launch.PropertiesLauncher"));
            }else command.addAll(List.of("-cp",System.getProperty("java.class.path"),"br.com.wadahouse.RecoveryLauncher"));
        }
        command.addAll(List.of("--data-dir",root.toString()));if(backup!=null)command.addAll(List.of("--backup",backup.toString()));
        new ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }
}
