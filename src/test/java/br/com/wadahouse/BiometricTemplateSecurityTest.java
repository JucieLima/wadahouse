package br.com.wadahouse;

import br.com.wadahouse.config.InstallationLock;
import br.com.wadahouse.service.biometric.TemplateCipher;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

class BiometricTemplateSecurityTest {
    @TempDir Path directory;
    @BeforeEach void key() { TestSupport.biometricKey(directory); }
    @AfterEach void clear() { System.clearProperty("wadahouse.biometric.key-file"); }

    @Test void usesFreshNonceAndAuthenticatesContentAndContext() {
        var cipher=new TemplateCipher();
        byte[] first=cipher.encrypt("TEST-ONLY","student:1"),second=cipher.encrypt("TEST-ONLY","student:1");
        assertThat(first).isNotEqualTo(second);
        assertThat(cipher.decrypt(first,"student:1")).isEqualTo("TEST-ONLY");
        assertThatThrownBy(()->cipher.decrypt(first,"student:2")).hasMessageContaining("proteção");
        first[first.length-1]^=1;
        assertThatThrownBy(()->cipher.decrypt(first,"student:1")).hasMessageContaining("proteção");
    }
    @Test void changedKeyCannotReadExistingCiphertext()throws Exception {
        var cipher=new TemplateCipher();byte[] encrypted=cipher.encrypt("TEST-ONLY","context");
        byte[] replacement=new byte[32];new java.security.SecureRandom().nextBytes(replacement);
        Files.writeString(Path.of(System.getProperty("wadahouse.biometric.key-file")),Base64.getEncoder().encodeToString(replacement));
        assertThatThrownBy(()->new TemplateCipher().decrypt(encrypted,"context")).hasMessageContaining("proteção");
    }
    @Test void missingKeyIsNeverRegenerated() {
        Path missing=directory.resolve("absent.key");System.setProperty("wadahouse.biometric.key-file",missing.toString());
        assertThatThrownBy(()->new TemplateCipher().encrypt("TEST-ONLY","context")).hasMessageContaining("Chave biométrica indisponível");
        assertThat(missing).doesNotExist();
    }
    @Test void rejectsKeyReadableByOtherAccounts()throws Exception {
        Path file=Path.of(System.getProperty("wadahouse.biometric.key-file"));
        var acl=Files.getFileAttributeView(file,AclFileAttributeView.class);
        if(acl!=null) {
            var entries=new ArrayList<>(acl.getAcl());
            var everyone=Files.getFileAttributeView(directory,AclFileAttributeView.class).getAcl().stream().map(AclEntry::principal).filter(p->{try{return !p.equals(Files.getOwner(file));}catch(java.io.IOException e){throw new IllegalStateException(e);}}).findFirst().orElseThrow();
            entries.add(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(everyone).setPermissions(AclEntryPermission.READ_DATA).build());acl.setAcl(entries);
        } else Files.setPosixFilePermissions(file,PosixFilePermissions.fromString("rw-r--r--"));
        assertThatThrownBy(()->new TemplateCipher().checkKey()).hasMessageContaining("Chave biométrica indisponível");
    }
    @Test void diagnosticLockExcludesAnotherOwnerAndReleasesAfterClose()throws Exception {
        try(var first=new InstallationLock(directory)) {
            assertThatThrownBy(()->new InstallationLock(directory)).hasMessageContaining("instalação está em uso");
        }
        try(var second=new InstallationLock(directory)) { assertThat(second).isNotNull(); }
    }
}
