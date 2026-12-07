package br.com.wadahouse.service;

import br.com.wadahouse.bootstrap.SdkInstallation;
import br.com.wadahouse.config.*;
import br.com.wadahouse.model.Permission;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

@Service
public final class BiometricPreferencesService {
    public record Settings(boolean enabled,String port,boolean effectiveEnabled,String effectivePort,String source) { }
    private final StoragePaths paths;private final Environment environment;private final AuthorizationService auth;private final SessionService session;
    public BiometricPreferencesService(StoragePaths paths,Environment environment,AuthorizationService auth,SessionService session){this.paths=paths;this.environment=environment;this.auth=auth;this.session=session;}
    private void require(long stamp){if(!session.isCurrent(stamp))throw new SecurityException("Sua sessão mudou.");auth.require(Permission.MANAGE_ACADEMY_SETTINGS);auth.require(Permission.MANAGE_BIOMETRICS);}
    public Settings read(long stamp){
        require(stamp);var p=new Properties();Path file=paths.config().resolve("biometric-device.properties");
        try{if(Files.exists(file))try(var in=Files.newInputStream(file)){p.load(in);}}catch(Exception e){throw new IllegalStateException("Não foi possível ler a configuração biométrica.",e);}
        return new Settings(Boolean.parseBoolean(p.getProperty("enabled","false")),p.getProperty("port","COM3"),environment.getProperty("wadahouse.biometric.enabled",Boolean.class,false),environment.getProperty("wadahouse.biometric.serial-port","COM3"),"Prioridade: argumentos de inicialização; propriedades JVM/ambiente; configuração salva; padrões.");
    }
    public void save(long stamp,boolean enabled,String port){
        require(stamp);if(port==null||!port.matches("COM[0-9]+"))throw new IllegalArgumentException("Selecione uma porta COM válida, por exemplo COM3.");
        try(var gate=StorageGate.read()){
            var p=new Properties();p.setProperty("enabled",Boolean.toString(enabled));p.setProperty("port",port);
            Path temp=Files.createTempFile(paths.config(),"biometric-preferences-",".tmp");try{try(var out=Files.newOutputStream(temp)){p.store(out,"Reader configuration; effective after restart");}require(stamp);Files.move(temp,paths.config().resolve("biometric-device.properties"),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}
        }catch(java.io.IOException e){throw new IllegalStateException("Não foi possível salvar a configuração. Confira as permissões do ambiente.",e);}
    }
    public List<String> ports(long stamp){
        require(stamp);try{
            var process=new ProcessBuilder(Path.of(System.getenv("SystemRoot"),"System32/WindowsPowerShell/v1.0/powershell.exe").toString(),"-NoProfile","-NonInteractive","-Command","[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);[IO.Ports.SerialPort]::GetPortNames() | Sort-Object").redirectErrorStream(true).start();
            String output=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);if(process.waitFor()!=0)throw new java.io.IOException();require(stamp);return output.lines().map(String::strip).filter(p->p.matches("COM[0-9]+")).toList();
        }catch(Exception e){throw new IllegalStateException("Não foi possível consultar as portas. Confira o driver e informe a porta COM do Gerenciador de Dispositivos.",e);}
    }
    public SdkInstallation.Status sdk(long stamp){require(stamp);return SdkInstallation.inspect();}
}
