package br.com.wadahouse.service.biometric.controlid;

import br.com.wadahouse.service.biometric.TemplateCipher;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.OffsetDateTime;
import java.util.*;

/** Diagnostic files only. Never inserts an academic association or a production template. */
final class DiagnosticEvidenceStore {
    private final Path root;
    private final TemplateCipher cipher;

    DiagnosticEvidenceStore(Path dataDirectory, TemplateCipher cipher) {
        this.root=dataDirectory.resolve("diagnostic-interference");
        this.cipher=cipher;
    }

    Session begin(String serial,long reference,long newId,PrintStream console)throws IOException {
        cipher.checkKey();
        Files.createDirectories(root);
        String operation=UUID.randomUUID().toString();
        Path directory=Files.createDirectory(root.resolve(operation));
        var report=new PrintStream(Files.newOutputStream(directory.resolve("report.log"),StandardOpenOption.CREATE_NEW),true,StandardCharsets.UTF_8);
        var session=new Session(directory,operation,serial,newId,report,console);
        session.log("TESTAR_INTERFERENCIA operação=%s modo=PASSIVE série=%s referência=%d novoID=%d",operation,serial,reference,newId);
        session.log("Relatório=%s",directory.resolve("report.log").toAbsolutePath());
        return session;
    }

    final class Session implements AutoCloseable {
        private final Path directory;
        private final String operation,serial;
        private final long newId;
        private final PrintStream report,console;
        private boolean reportFailed;
        Session(Path directory,String operation,String serial,long newId,PrintStream report,PrintStream console) {
            this.directory=directory;this.operation=operation;this.serial=serial;this.newId=newId;this.report=report;this.console=console;
        }
        void log(String format,Object... values) {
            String line=OffsetDateTime.now()+" "+String.format(Locale.ROOT,format,values);
            console.println(line);report.println(line);
            if(report.checkError() && !reportFailed){
                reportFailed=true;
                console.println("Falha ao gravar relatório. Preserve a saída do console; o registro em disco está incompleto.");
            }
        }
        void requireWritable() {
            if(reportFailed || report.checkError())throw new IllegalStateException("Relatório indisponível; cadastro não autorizado.");
        }
        void saveNewTemplate(String template,String compatibility)throws IOException {
            String hash=TemplateCipher.hash(template);
            String context="WADA-DIAGNOSTIC-1:"+operation+":"+Base64.getEncoder().encodeToString(serial.getBytes(StandardCharsets.UTF_8))+":"+newId+":"+hash;
            byte[] encrypted=cipher.encrypt(template,context);
            // Verify the envelope before publishing it; no raw biometric material is written.
            try {
                if(!template.equals(cipher.decrypt(encrypted,context)))throw new IllegalStateException("Criptografia não confirmada.");
                var metadata=new Properties();
                metadata.setProperty("version","WADA-DIAGNOSTIC-1");metadata.setProperty("operation",operation);
                metadata.setProperty("serial",serial);metadata.setProperty("template.id",Long.toString(newId));
                metadata.setProperty("sha256",hash);metadata.setProperty("characters",Integer.toString(template.length()));
                metadata.setProperty("compatibility",compatibility);metadata.setProperty("aad",context);
                metadata.setProperty("created.at",OffsetDateTime.now().toString());
                // CREATE_NEW: even a repeated call must never replace existing diagnostic evidence.
                try(var output=Files.newOutputStream(directory.resolve("new-template.properties"),StandardOpenOption.CREATE_NEW)) {
                    metadata.store(output,"Metadados de diagnostico; sem template ou chave");
                }
                Files.write(directory.resolve("new-template.enc"),encrypted,StandardOpenOption.CREATE_NEW);
                if(!Arrays.equals(encrypted,Files.readAllBytes(directory.resolve("new-template.enc"))))throw new IOException("Persistência não confirmada.");
                log("Novo template criptografado preservado ID=%d SHA-256=%s arquivo=%s; sem vínculo acadêmico",newId,hash,directory.resolve("new-template.enc").toAbsolutePath());
            }finally{Arrays.fill(encrypted,(byte)0);}
        }
        @Override public void close() { report.close(); }
    }
}
