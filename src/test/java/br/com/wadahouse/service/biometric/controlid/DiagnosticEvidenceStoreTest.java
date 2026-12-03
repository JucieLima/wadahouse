package br.com.wadahouse.service.biometric.controlid;

import br.com.wadahouse.service.biometric.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DiagnosticEvidenceStoreTest {
    @TempDir Path directory;
    private TemplateCipher cipher;
    private DiagnosticEvidenceStore store;
    @BeforeEach void setup(){
        var files=mock(BiometricKeyFiles.class);when(files.load()).thenAnswer(i->new byte[32]);
        cipher=new TemplateCipher(files);store=new DiagnosticEvidenceStore(directory,cipher);
    }
    @Test void archiveIsEncryptedAuthenticatedAndCannotOverwriteEvidence()throws Exception{
        String template=Base64.getEncoder().encodeToString("DIAGNOSTIC_TEMPLATE_ONLY".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        try(var session=store.begin("serial",1,2,new PrintStream(OutputStream.nullOutputStream()))){
            session.saveNewTemplate(template,"ICS");
            Path folder;try(var entries=Files.list(directory.resolve("diagnostic-interference"))){folder=entries.findFirst().orElseThrow();}
            byte[] before=Files.readAllBytes(folder.resolve("new-template.enc"));
            assertThatThrownBy(()->session.saveNewTemplate("different","ICS")).isInstanceOf(FileAlreadyExistsException.class);
            assertThat(Files.readAllBytes(folder.resolve("new-template.enc"))).isEqualTo(before);
            var metadata=new Properties();try(var in=Files.newInputStream(folder.resolve("new-template.properties"))){metadata.load(in);}
            assertThat(cipher.decrypt(before,metadata.getProperty("aad"))).isEqualTo(template);
            assertThatThrownBy(()->cipher.decrypt(before,"altered context")).isInstanceOf(IllegalStateException.class);
            assertThat(Files.readString(folder.resolve("new-template.properties"))).doesNotContain(template);
            assertThat(Files.readString(folder.resolve("report.log"))).doesNotContain(template,"different");
        }
    }
    @Test void unusableKeyPreventsCreatingAnExperiment()throws Exception{
        var broken=mock(TemplateCipher.class);doThrow(new IllegalStateException("Chave indisponível")).when(broken).checkKey();
        assertThatThrownBy(()->new DiagnosticEvidenceStore(directory,broken).begin("serial",1,2,System.out)).isInstanceOf(IllegalStateException.class);
        assertThat(directory.resolve("diagnostic-interference")).doesNotExist();
    }
}
