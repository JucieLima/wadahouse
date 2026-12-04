package br.com.wadahouse.service.biometric.controlid;

import java.nio.file.*;
import java.io.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

class NativeLibraryEvidenceTest {
    @TempDir Path directory;
    @Test void selectedFileMustBeAmd64AndHaveTheExactHash()throws Exception {
        byte[] pe=new byte[256];pe[0]='M';pe[1]='Z';pe[60]=64;pe[64]='P';pe[65]='E';pe[68]=0x64;pe[69]=(byte)0x86;
        Path file=Files.write(directory.resolve("cidbio.dll"),pe);
        NativeLibraryEvidence.validate(file,NativeLibraryEvidence.sha256(file));
        assertThatThrownBy(()->NativeLibraryEvidence.validate(file,"0".repeat(64))).isInstanceOf(IOException.class).hasMessageContaining("SHA-256");
        pe[68]=0x4c;pe[69]=1;Files.write(file,pe);
        assertThatThrownBy(()->NativeLibraryEvidence.validate(file,NativeLibraryEvidence.sha256(file))).hasMessageContaining("AMD64");
    }
    @Test void operatingSystemEvidenceMustMatchSelectedFileAndIncludeJni()throws Exception {
        Path selected=Files.writeString(directory.resolve("cidbio.dll"),"fake");Path other=Files.writeString(directory.resolve("other-cidbio.dll"),"other");
        String hash=NativeLibraryEvidence.sha256(selected);
        var exact=new NativeLibraryEvidence.Module(selected,hash);
        var wrong=new NativeLibraryEvidence.Module(other,NativeLibraryEvidence.sha256(other));
        var jni=new NativeLibraryEvidence.Module(directory.resolve("jna-temporary.dll"),NativeLibraryEvidence.JNA_X64_SHA256);
        var out=new PrintStream(OutputStream.nullOutputStream());
        NativeLibraryEvidence.confirm(List.of(exact,jni),selected,hash,out);
        assertThatThrownBy(()->NativeLibraryEvidence.confirm(List.of(wrong,jni),selected,hash,out)).hasMessageContaining("diverge");
        assertThatThrownBy(()->NativeLibraryEvidence.confirm(List.of(exact,wrong,jni),selected,hash,out)).hasMessageContaining("múltiplas");
        assertThatThrownBy(()->NativeLibraryEvidence.confirm(List.of(exact),selected,hash,out)).hasMessageContaining("jnidispatch");
    }
    @Test void preparingAnExternalVariantRejectsUnapprovedBytesWithoutLoadingJna()throws Exception {
        Path sdk=directory.resolve("sdk");Path source=sdk.resolve("lib/C_C++/win64/libcidbio.dll");Files.createDirectories(source.getParent());Files.writeString(source,"invalid");
        assertThatThrownBy(()->IsolationDiagnostic.prepare(IsolationDiagnostic.Variant.EXTERNAL_WIN64,sdk,directory.resolve("private-copy")))
            .isInstanceOf(IOException.class);
        assertThat(Files.readString(source)).isEqualTo("invalid");
    }
}
