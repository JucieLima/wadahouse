package br.com.wadahouse.service.biometric.controlid;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Observes OS modules in this JVM; never opens another SDK session. */
final class NativeLibraryEvidence {
    static final String JNA_X64_SHA256="0525f9e2db0146f7abcc8cd86cf4fb01721fad0d5c9a1806b5805bb789eb8c98";
    record Module(Path path,String hash) { }
    private NativeLibraryEvidence() { }
    static String sha256(Path path)throws IOException {
        try(var in=Files.newInputStream(path)) {
            var digest=MessageDigest.getInstance("SHA-256");
            byte[] buffer=new byte[65536];for(int count;(count=in.read(buffer))!=-1;)digest.update(buffer,0,count);
            return HexFormat.of().formatHex(digest.digest());
        }catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    static void validate(Path dll,String expectedHash)throws IOException {
        byte[] header=new byte[4096];int count;
        try(var in=Files.newInputStream(dll)){count=in.readNBytes(header,0,header.length);}
        if(count<64 || header[0]!='M' || header[1]!='Z')throw new IOException("Arquivo selecionado não é PE Windows.");
        var data=java.nio.ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int pe=data.getInt(60);
        if(pe<0 || pe>count-6 || data.getInt(pe)!=0x4550 || Short.toUnsignedInt(data.getShort(pe+4))!=0x8664)
            throw new IOException("A DLL selecionada deve ter arquitetura AMD64.");
        if(!sha256(dll).equalsIgnoreCase(expectedHash))throw new IOException("SHA-256 da DLL diverge da variante selecionada. Experimento bloqueado.");
    }
    static List<Module> modules()throws IOException,InterruptedException {
        String command="[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false); (Get-Process -Id "+ProcessHandle.current().pid()+").Modules | ForEach-Object { $_.FileName }";
        Path powershell=Path.of(System.getenv("SystemRoot"),"System32","WindowsPowerShell","v1.0","powershell.exe");
        var process=new ProcessBuilder(powershell.toString(),"-NoProfile","-NonInteractive","-Command",command).redirectErrorStream(true).start();
        var output=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
        if(process.waitFor()!=0)throw new IOException("Não foi possível observar módulos do processo. Experimento bloqueado.");
        List<Module> result=new ArrayList<>();
        for(String line:output.split("\\R")) {
            if(line.isBlank())continue;
            Path path=Path.of(line.strip()).toAbsolutePath().normalize();
            if(!Files.isRegularFile(path))continue;
            try { result.add(new Module(path,sha256(path))); }
            catch(IOException e){
                if(path.getFileName().toString().toLowerCase(Locale.ROOT).matches(".*(cidbio|jnidispatch|^jna).*"))throw e;
            }
        }
        return result;
    }
    static void confirm(List<Module> modules,Path selected,String hash,PrintStream out)throws IOException {
        var cid=modules.stream().filter(m->m.path().getFileName().toString().toLowerCase(Locale.ROOT).contains("cidbio")).toList();
        if(cid.size()!=1 || !Files.isSameFile(cid.getFirst().path(),selected) || !cid.getFirst().hash().equalsIgnoreCase(hash))
            throw new IOException("DLL CIDBio observada diverge da seleção ou há múltiplas cópias. Sessão SDK não iniciada.");
        var jna=modules.stream().filter(m->m.hash().equals(JNA_X64_SHA256)).toList();
        if(jna.size()!=1)throw new IOException("jnidispatch x64 4.5.1 não foi confirmado por hash nos módulos. Sessão SDK não iniciada.");
        out.printf("DLL CIDBio OBSERVADA=%s SHA-256=%s%n",cid.getFirst().path(),cid.getFirst().hash());
        out.printf("jnidispatch OBSERVADO=%s SHA-256=%s%n",jna.getFirst().path(),jna.getFirst().hash());
    }
    static void environment(PrintStream out) {
        out.printf("PID JVM=%d Java absoluto=%s%n",ProcessHandle.current().pid(),ProcessHandle.current().info().command().orElse("não informado"));
        for(String key:List.of("java.version","java.vm.name","os.arch","sun.arch.data.model","user.dir","java.library.path","jna.library.path","jna.boot.library.path","jna.platform.library.path","jna.tmpdir","java.io.tmpdir","jna.nosys","jna.noclasspath","jna.nounpack","jna.encoding"))
            out.printf("%s=%s%n",key,System.getProperty(key,"<não definida>"));
    }
}
