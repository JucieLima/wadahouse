package br.com.wadahouse.service.biometric.controlid;

import br.com.wadahouse.config.InstallationLock;
import com.sun.jna.NativeLibrary;
import java.io.*;
import java.nio.file.*;

/** Installed support entrypoint. No Spring/SQLite, templates, capture or parameter writes. */
public final class DistributionDiagnostic {
    private DistributionDiagnostic(){}
    public static void main(String[] args) {
        DiagnosticConsole.configureUtf8();
        for(String key:java.util.List.of("java.version","java.home","os.arch","sun.arch.data.model","jna.library.path"))System.out.println(key+"="+System.getProperty(key,"não informado"));
        System.out.println(System.getProperty("wadahouse.sdk.status","SDK: conferência explícita da seleção técnica."));
        if(args.length!=4)throw new IllegalArgumentException("Use: <dados> <COM> <DLL> <metadata|connect>.");
        Path root=Path.of(args[0]).toAbsolutePath().normalize(),dll=Path.of(args[2]).toAbsolutePath().normalize();
        System.out.println("Porta selecionada="+args[1]);
        try {
            if(!Files.isDirectory(root.resolve("config")))throw new IOException("Diretório de uma instalação existente não encontrado. Nenhum banco será criado.");
            try(var installation=new InstallationLock(root,"installation.lock");var biometric=new InstallationLock(root.resolve("config"))){
                System.out.println("Exclusividade da instalação e leitor confirmada.");
                var wrapper=Class.forName("CIDBio.CIDBio",false,DistributionDiagnostic.class.getClassLoader());
                System.out.println("SDK externo="+wrapper.getProtectionDomain().getCodeSource().getLocation());
                String hash=NativeLibraryEvidence.sha256(dll);
                NativeLibraryEvidence.validate(dll,hash);
                System.out.println("DLL AMD64="+dll+" SHA-256="+hash);
                if("metadata".equals(args[3])){
                    System.out.println("Metadados concluídos. Nenhuma biblioteca nativa ou sessão do leitor iniciada.");return;
                }
                if(!"connect".equals(args[3]))throw new IllegalArgumentException("Modalidade inválida.");
                NativeLibrary.getInstance(dll.toString());
                NativeLibrary.addSearchPath("cidbio",dll.getParent().toString());
                if(!Files.isSameFile(NativeLibrary.getInstance("cidbio").getFile().toPath(),dll))throw new IOException("Resolução nativa divergente; conexão bloqueada.");
                Class.forName("CIDBio.CIDBio$CLibrary",true,DistributionDiagnostic.class.getClassLoader());
                NativeLibraryEvidence.confirm(NativeLibraryEvidence.modules(),dll,hash,new PrintStream(OutputStream.nullOutputStream()));
                System.out.println("DLL selecionada observada e JNA x64 confirmada por SHA-256; sessão nativa exclusiva.");
                BasicSession.run(new NativeControlIdSdk(),args[1],System.out);
            }
        }catch(Exception | LinkageError failure){
            System.out.println("Diagnóstico não concluído: "+failure.getClass().getSimpleName()+": "+failure.getMessage());
            System.out.println("Preserve os dados. Confira permissões, SDK x64, driver, porta COM e programas que usam o leitor.");
            System.exit(1);
        }
    }
    static final class BasicSession {
        static void code(String operation,CIDBio.RetCode code,PrintStream out){
            String numeric="não informado";
            // Official Java wrapper exposes Compare, but no numeric getter. No native call here.
            if(code!=null)for(int n=-1000;n<=1000;n++)if(code.Compare(n)){numeric=Integer.toString(n);break;}
            out.println(operation+": "+code+" ("+numeric+")");
        }
        static void run(ControlIdSdk sdk,String port,PrintStream out)throws IOException {
            var serial=sdk.setSerialPort(port);code("SetSerialCommPort",serial,out);
            if(serial!=CIDBio.RetCode.SUCCESS)throw new IOException("Porta serial não configurada; confira a porta selecionada.");
            var initialized=sdk.initialize();code("Init",initialized,out);
            if(initialized!=CIDBio.RetCode.SUCCESS)throw new IOException("Equipamento não inicializado; confira driver, USB, porta e outros programas. Nenhuma sessão foi adotada.");
            try {
                var info=sdk.information();code("GetDeviceInfo",info.getRetCode(),out);
                if(info.getRetCode()!=CIDBio.RetCode.SUCCESS)throw new IOException("Consulta do equipamento não confirmada.");
                out.println("Modelo="+info.getModel()+" firmware="+info.getVersion());
            }finally {
                var terminated=sdk.terminate();code("Terminate",terminated,out);
                if(terminated!=CIDBio.RetCode.SUCCESS)throw new IOException("Encerramento não confirmado; não abra outra sessão antes de verificar.");
            }
        }
    }
}
