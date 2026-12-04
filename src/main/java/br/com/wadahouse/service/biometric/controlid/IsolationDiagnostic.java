package br.com.wadahouse.service.biometric.controlid;

import com.sun.jna.NativeLibrary;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Explicit experimental entrypoint. It has no database, enrollment or parameter write commands. */
public final class IsolationDiagnostic {
    enum Variant {
        EXTERNAL_WIN64("lib/C_C++/win64/libcidbio.dll","e9ddfff1f7476fe4039f08ec501bc22f8d0b0d8fbb4357a5a23dbef67a336702"),
        EXTERNAL_WIN32_X64("lib/C_C++/win32/libcidbio.dll","c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60"),
        EMBEDDED_X64(null,"76b4e5d43b69e5da3b7cfffc9ff3c575fc288f761fd00fe3abc89f1cd0333a5f");
        final String relative,hash;
        Variant(String relative,String hash){this.relative=relative;this.hash=hash;}
    }
    private IsolationDiagnostic(){ }
    static Path prepare(Variant variant,Path sdkRoot,Path destination)throws IOException {
        Files.createDirectories(destination);
        Path selected=destination.resolve("cidbio.dll").toAbsolutePath().normalize();
        // A private copy avoids modifying any vendor component or installation directory.
        if(variant.relative!=null)Files.copy(sdkRoot.resolve(variant.relative),selected);
        else try(var in=IsolationDiagnostic.class.getResourceAsStream("/win32-x86-64/cidbio.dll")) {
            if(in==null)throw new IOException("Recurso x64 não encontrado no CIDBio.jar do classpath.");
            Files.copy(in,selected);
        }
        NativeLibraryEvidence.validate(selected,variant.hash);
        return selected;
    }
    public static void main(String[] args)throws Exception {
        DiagnosticConsole.configureUtf8();
        if(args.length!=3)throw new IllegalArgumentException("Use: <EXTERNAL_WIN64|EXTERNAL_WIN32_X64|EMBEDDED_X64> <pasta SDK> <COM>.");
        if(!System.getProperty("os.name").startsWith("Windows") || !"64".equals(System.getProperty("sun.arch.data.model")))
            throw new IllegalStateException("O experimento exige Windows e JVM de 64 bits.");
        Variant variant=Variant.valueOf(args[0]);
        Path selected=prepare(variant,Path.of(args[1]).toAbsolutePath(),Files.createTempDirectory("wadahouse-sdk-"));
        System.setProperty("jna.library.path",selected.getParent().toString());
        System.setProperty("jna.debug_load","true");System.setProperty("jna.debug_load.jna","true");
        NativeLibraryEvidence.environment(System.out);
        System.out.printf("Variante ESPERADA=%s SHA-256=%s cópia privada=%s%n",variant,variant.hash,selected);
        // Load the absolute file first. Verify the vendor's name resolves to the same file.
        // No SDK function, including SetSerialCommPort, runs before both checks pass.
        NativeLibrary.getInstance(selected.toString());
        NativeLibrary.addSearchPath("cidbio",selected.getParent().toString());
        var named=NativeLibrary.getInstance("cidbio");
        if(!Files.isSameFile(named.getFile().toPath(),selected))throw new IOException("Resolução JNA por nome divergente. Experimento bloqueado.");
        // Initialize the vendor's exact binding (library loading only, no CIDBIO_* call),
        // then observe OS modules. This also checks any different JNA options in that binding.
        Class.forName("CIDBio.CIDBio$CLibrary",true,IsolationDiagnostic.class.getClassLoader());
        NativeLibraryEvidence.confirm(NativeLibraryEvidence.modules(),selected,variant.hash,System.out);
        System.out.println("Variante OBSERVADA confirmada="+variant+". Iniciando sessão exclusiva de leitura.");
        ReadOnlySdkExperiment.run(new NativeControlIdSdk(),args[2],new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8)),System.out);
        // Keep the private DLL for evidence; Windows may still map it. Never delete loaded files.
    }
}
