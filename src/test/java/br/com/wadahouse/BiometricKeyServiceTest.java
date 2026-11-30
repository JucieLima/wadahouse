package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.BiometricTemplateRepository;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.biometric.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.sqlite.SQLiteDataSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BiometricKeyServiceTest {
    @TempDir Path directory;
    final AtomicReference<String> override=new AtomicReference<>("");
    BiometricKeyFiles files;TemplateCipher cipher;BiometricTemplateRepository templates;BiometricKeyService service;
    AuthorizationService authorization;SessionService session;JdbcTemplate jdbc;
    @BeforeEach void setup()throws Exception {
        files=new BiometricKeyFiles(directory,directory.resolve("secrets/biometric.key"),override::get);cipher=new TemplateCipher(files);
        var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+directory.resolve("test.db"));source.setEnforceForeignKeys(true);
        jdbc=new JdbcTemplate(source);jdbc.execute("CREATE TABLE student(id INTEGER PRIMARY KEY)");jdbc.update("INSERT INTO student VALUES(1)");
        templates=new BiometricTemplateRepository(jdbc,cipher);templates.initialize();
        authorization=mock(AuthorizationService.class);session=mock(SessionService.class);when(session.isCurrent(1)).thenReturn(true);
        service=new BiometricKeyService(cipher,templates,authorization,session);
    }
    private Path otherKey() {
        Path key=directory.resolve("other/biometric.key");
        new BiometricKeyFiles(directory.resolve("other-data"),key,()->"").createNew();return key;
    }
    private void store(long id) {templates.store(new StudentBiometric("link"+id,1,"device",id,"Indicador",Instant.now()),"TEST-ONLY-"+id,"test");}
    @Test void initializesFirstKeyExplicitlyAtDefaultAndReusesItWithoutChangingBytes()throws Exception {
        assertThat(service.status(1).state()).isEqualTo(BiometricKeyFiles.State.MISSING);assertThat(service.status(1).canInitialize()).isTrue();
        assertThat(files.activePath()).doesNotExist();
        assertThat(service.initialize(1).state()).isEqualTo(BiometricKeyFiles.State.AVAILABLE);
        byte[] original=Files.readAllBytes(files.activePath());
        assertThat(service.status(1).canInitialize()).isFalse();
        assertThatThrownBy(()->service.initialize(1)).hasMessageContaining("bloqueada");
        assertThat(Files.readAllBytes(files.activePath())).isEqualTo(original);
    }
    @Test void environmentOverrideHasPriorityEvenWhenMissingAndDefaultExists() {
        service.initialize(1);Path defaultKey=files.activePath();override.set(directory.resolve("missing.key").toString());
        assertThat(service.status(1).state()).isEqualTo(BiometricKeyFiles.State.MISSING);assertThat(files.activePath()).isNotEqualTo(defaultKey);
        assertThat(service.status(1).canInitialize()).isFalse();
        assertThatThrownBy(()->service.locate(1,defaultKey)).hasMessageContaining("prioridade");
        assertThat(files.selectionFile()).doesNotExist();
    }
    @Test void invalidExistingKeyIsNeverModifiedOrReplaced()throws Exception {
        Path key=otherKey();Files.writeString(key,"invalid");override.set(key.toString());
        assertThat(service.status(1).state()).isEqualTo(BiometricKeyFiles.State.INVALID);
        assertThatThrownBy(()->service.initialize(1)).hasMessageContaining("bloqueada");
        assertThat(Files.readString(key)).isEqualTo("invalid");
    }
    @Test void incorrectPermissionsHaveTheirOwnStateAndAreNeverWeakened()throws Exception {
        Path key=otherKey();override.set(key.toString());var acl=Files.getFileAttributeView(key,AclFileAttributeView.class);
        if(acl!=null) {
            var entries=new ArrayList<>(acl.getAcl());var other=Files.getFileAttributeView(directory,AclFileAttributeView.class).getAcl().stream().map(AclEntry::principal).filter(p->{try{return !p.equals(Files.getOwner(key));}catch(Exception e){throw new IllegalStateException(e);}}).findFirst().orElseThrow();
            entries.add(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(other).setPermissions(AclEntryPermission.READ_DATA).build());acl.setAcl(entries);
        } else Files.setPosixFilePermissions(key,PosixFilePermissions.fromString("rw-r--r--"));
        assertThat(service.status(1).state()).isEqualTo(BiometricKeyFiles.State.INSECURE_PERMISSIONS);
        assertThat(service.status(1).canInitialize()).isFalse();
    }
    @Test void locatesCompatibleOriginalAndPersistsOnlyItsPathWithoutChangingEitherKeyOrCiphertext()throws Exception {
        service.initialize(1);store(1);store(2);Path original=files.activePath();
        byte[] keyBytes=Files.readAllBytes(original),encrypted=jdbc.queryForObject("SELECT encrypted FROM biometric_template WHERE template_id=1",byte[].class);
        Path restored=otherKey();Files.write(restored,keyBytes);Files.delete(original);
        assertThat(service.locate(1,restored).verifiedTemplates()).isEqualTo(2);
        assertThat(new BiometricKeyFiles(directory,files.defaultLocation(),()->"").activePath()).isEqualTo(restored);
        assertThat(templates.read("device",1)).contains("TEST-ONLY-1");
        assertThat(Files.readAllBytes(restored)).isEqualTo(keyBytes);
        assertThat(jdbc.queryForObject("SELECT encrypted FROM biometric_template WHERE template_id=1",byte[].class)).isEqualTo(encrypted);
        assertThat(Files.readString(files.selectionFile())).doesNotContain(new String(keyBytes,java.nio.charset.StandardCharsets.UTF_8));
    }
    @Test void wrongCandidateNeverChangesTheSelectedKeyOrStoredTemplates() {
        service.initialize(1);store(1);Path original=files.activePath();Path wrong=otherKey();
        assertThatThrownBy(()->service.locate(1,wrong)).hasMessageContaining("proteção");
        assertThat(files.activePath()).isEqualTo(original);assertThat(files.selectionFile()).doesNotExist();
        assertThat(templates.read("device",1)).contains("TEST-ONLY-1");
    }
    @Test void validatesEveryTemplateNotOnlyTheFirst() {
        service.initialize(1);store(1);store(2);jdbc.update("UPDATE biometric_template SET encrypted=x'00' WHERE template_id=2");
        assertThatThrownBy(()->service.locate(1,files.activePath())).hasMessageContaining("proteção");
        assertThat(service.status(1).state()).isEqualTo(BiometricKeyFiles.State.INVALID);assertThat(files.selectionFile()).doesNotExist();
    }
    @Test void durableEvidenceAndVerifierSurviveDeletionOfAllTemplatesAndTheKeyDirectory()throws Exception {
        service.initialize(1);store(1);templates.delete("device",1);Path original=files.activePath();Files.delete(original);Files.delete(original.getParent());
        assertThat(service.status(1).canInitialize()).isFalse();assertThatThrownBy(()->service.initialize(1)).hasMessageContaining("bloqueada");
        assertThatThrownBy(()->service.locate(1,otherKey())).hasMessageContaining("proteção");
    }
    @Test void legacyOperationsWithoutEncryptionDoNotProveAFormerKey() {
        jdbc.execute("CREATE TABLE biometric_operation(action TEXT,state TEXT)");jdbc.update("INSERT INTO biometric_operation VALUES('ENROLL','LINKED')");templates.initialize();
        assertThat(service.status(1).canInitialize()).isTrue();
    }
    @Test void failedCreationRetainsItsReservationAndNeverAutomaticallyRetries() {
        files=new BiometricKeyFiles(directory,directory.resolve("missing-parent/secrets/biometric.key"),()->"");
        cipher=new TemplateCipher(files);templates=new BiometricTemplateRepository(jdbc,cipher);
        service=new BiometricKeyService(cipher,templates,authorization,session);
        assertThatThrownBy(()->service.initialize(1)).hasMessageContaining("inicialização segura");
        assertThat(templates.hasEvidence()).isTrue();assertThat(service.status(1).canInitialize()).isFalse();assertThat(files.activePath()).doesNotExist();
    }
    @Test void staleOrUnauthorizedSessionCannotReadStatusOrInitializeOrSelect() {
        when(session.isCurrent(1)).thenReturn(false);
        assertThatThrownBy(()->service.status(1)).isInstanceOf(SecurityException.class);
        when(session.isCurrent(1)).thenReturn(true);doThrow(new SecurityException("Sem permissão")).when(authorization).require(Permission.MANAGE_BIOMETRICS);
        assertThatThrownBy(()->service.status(1)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(()->service.initialize(1)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(()->service.locate(1,directory.resolve("unused.key"))).isInstanceOf(SecurityException.class);
        assertThat(templates.hasEvidence()).isFalse();assertThat(files.activePath()).doesNotExist();
    }
}
