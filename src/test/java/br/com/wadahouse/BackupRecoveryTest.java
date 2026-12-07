package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.backup.*;
import java.nio.file.*;
import java.nio.channels.FileChannel;
import java.nio.file.attribute.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

/** Production-layout data is entirely fictitious and temporary. No SDK or operational environment. */
class BackupRecoveryTest {
    @TempDir Path directory;
    static final String PASSWORD="Senha exclusiva do backup fictício 57!";
    String oldKey;
    @BeforeEach void isolate(){oldKey=System.getProperty("wadahouse.biometric.key-file");System.setProperty("wadahouse.biometric.key-file","");}
    @AfterEach void restoreProperty(){if(oldKey==null)System.clearProperty("wadahouse.biometric.key-file");else System.setProperty("wadahouse.biometric.key-file",oldKey);}
    ConfigurableApplicationContext start(Path root){return ProductionSetupRecoveryTest.start(root);}
    void setup(ConfigurableApplicationContext context){ProductionSetupRecoveryTest.setup(context);context.getBean(AuthenticationService.class).login("admin.local",ProductionSetupRecoveryTest.PASSWORD);}
    static int count(Path root)throws Exception {try(var c=DriverManager.getConnection("jdbc:sqlite:"+root.resolve("database/wadahouse.db"));var s=c.createStatement();var r=s.executeQuery("SELECT count(*) FROM student")){r.next();return r.getInt(1);}}
    @Test void consistentEncryptedBackupRestoresKeyTemplatesAndFilesAndPreservesPreviousEnvironment()throws Exception {
        Path root=directory.resolve("active"),exports=Files.createDirectory(directory.resolve("exports"));BackupService.Entry entry;byte[] key;
        try(var context=start(root)){
            setup(context);var students=context.getBean(StudentService.class);var student=students.save(new Student(null,"Aluno fictício recuperável","","",null,Belt.BLUE,null,true));
            var association=new StudentBiometric(UUID.randomUUID().toString(),student.id(),"FAKE-BACKUP-READER",15,"Indicador direito",Instant.now());context.getBean(StudentBiometricRepository.class).insert(association);
            context.getBean(BiometricTemplateRepository.class).store(association,"QUJDREVGRw==","fixture-format");
            Files.writeString(root.resolve("uploads/fixture.txt"),"Arquivo fictício indispensável");key=Files.readAllBytes(root.resolve("security/biometric.key"));
            var backups=context.getBean(BackupService.class);long stamp=context.getBean(SessionService.class).generation();
            // The backup must wait for an already-open SQLite transaction and include its committed state.
            var source=context.getBean(javax.sql.DataSource.class);CompletableFuture<BackupService.Entry> pending;
            try(var connection=source.getConnection();var statement=connection.createStatement()){
                connection.setAutoCommit(false);statement.executeUpdate("UPDATE student SET full_name='Nome confirmado no snapshot'");
                var entered=new CountDownLatch(1);pending=CompletableFuture.supplyAsync(()->{entered.countDown();return backups.create(stamp,exports,PASSWORD.toCharArray());});assertThat(entered.await(3,TimeUnit.SECONDS)).isTrue();Thread.sleep(100);assertThat(pending.isDone()).isFalse();connection.commit();
            }
            entry=pending.get(60,TimeUnit.SECONDS);assertThat(entry.status()).contains("Íntegro");
            var checked=backups.verify(stamp,Path.of(entry.file()),PASSWORD.toCharArray());assertThat(checked.templates()).isEqualTo(1);assertThat(checked.files()).isGreaterThanOrEqualTo(4);
            assertThat(new String(Files.readAllBytes(Path.of(entry.file())),java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("biometric.key","Nome confirmado","QUJDREVGRw==");
            byte[] original=Files.readAllBytes(root.resolve("database/wadahouse.db"));
            assertThatThrownBy(()->backups.verify(stamp,Path.of(entry.file()),"Senha errada para teste".toCharArray())).isInstanceOf(IllegalArgumentException.class);
            assertThat(Files.readAllBytes(root.resolve("database/wadahouse.db"))).isEqualTo(original);
            students.save(new Student(null,"Registro posterior que será preservado no retorno","","",null,Belt.WHITE,null,true));Files.writeString(root.resolve("uploads/after.txt"),"posterior");
        }
        var recovery=new OfflineRecovery();Path previous;
        try(var prepared=recovery.prepare(Path.of(entry.file()),PASSWORD.toCharArray())){
            assertThat(prepared.verified().templates()).isEqualTo(1);previous=recovery.restore(prepared,root,true);
        }
        assertThat(count(root)).isEqualTo(1);assertThat(count(previous)).isEqualTo(2);assertThat(Files.readAllBytes(root.resolve("security/biometric.key"))).isEqualTo(key);
        assertThat(Files.readString(root.resolve("uploads/fixture.txt"))).contains("indispensável");assertThat(root.resolve("uploads/after.txt")).doesNotExist();assertThat(previous.resolve("uploads/after.txt")).exists();
        var acl=Files.getFileAttributeView(root.resolve("security/biometric.key"),AclFileAttributeView.class);if(acl!=null)assertThat(acl.getAcl()).allMatch(e->e.type()!=AclEntryType.ALLOW||e.principal().equals(owner(root.resolve("security/biometric.key"))));
        try(var restarted=start(root)){
            restarted.getBean(AuthenticationService.class).login("admin.local",ProductionSetupRecoveryTest.PASSWORD);
            assertThat(restarted.getBean(BiometricTemplateRepository.class).validateCandidate(root.resolve("security/biometric.key"))).isEqualTo(1);
            assertThat(restarted.getBean(JdbcTemplate.class).queryForObject("SELECT full_name FROM student",String.class)).isEqualTo("Nome confirmado no snapshot");
            assertThat(restarted.getBeansOfType(br.com.wadahouse.service.biometric.BiometricReader.class)).isEmpty();
        }
        byte[] changed=Files.readAllBytes(Path.of(entry.file()));changed[changed.length/2]^=1;Path corrupt=Files.write(exports.resolve("corrupt.wbackup"),changed);
        Path untouched=directory.resolve("must-not-exist");assertThatThrownBy(()->recovery.prepare(corrupt,PASSWORD.toCharArray())).isInstanceOf(java.io.IOException.class);assertThat(untouched).doesNotExist();
    }
    private static UserPrincipal owner(Path path){try{return Files.getOwner(path);}catch(Exception e){throw new IllegalStateException(e);}}
    @Test void interruptedReplacementKeepsOriginalAndCanBeRolledBack()throws Exception {
        Assumptions.assumeTrue(System.getProperty("os.name").startsWith("Windows"));
        Path root=directory.resolve("active"),exports=Files.createDirectory(directory.resolve("exports"));BackupService.Entry entry;
        try(var context=start(root)){setup(context);context.getBean(StudentService.class).save(new Student(null,"Anterior preservado","","",null,Belt.WHITE,null,true));entry=context.getBean(BackupService.class).create(context.getBean(SessionService.class).generation(),exports,PASSWORD.toCharArray());}
        var recovery=new OfflineRecovery();
        try(var prepared=recovery.prepare(Path.of(entry.file()),PASSWORD.toCharArray());var unavailable=FileChannel.open(root.resolve("security/biometric.key"),Set.of(StandardOpenOption.READ,com.sun.nio.file.ExtendedOpenOption.NOSHARE_DELETE))){
            assertThatThrownBy(()->recovery.restore(prepared,root,true)).isInstanceOf(java.io.IOException.class);
            assertThat(root.resolve("recovery-in-progress.properties")).exists();
            assertThatThrownBy(()->start(root)).hasStackTraceContaining("Recuperação interrompida");
        }
        recovery.rollback(root);assertThat(root.resolve("recovery-in-progress.properties")).doesNotExist();assertThat(count(root)).isEqualTo(1);
        try(var reopened=start(root)){assertThat(reopened.getBean(InitialSetupService.class).state()).isEqualTo(InitialSetupService.State.READY);}
    }
    @Test void applicationLockPreventsOfflineRestore()throws Exception {
        Path root=directory.resolve("active"),exports=Files.createDirectory(directory.resolve("exports"));var recovery=new OfflineRecovery();
        try(var context=start(root)){
            setup(context);var entry=context.getBean(BackupService.class).create(context.getBean(SessionService.class).generation(),exports,PASSWORD.toCharArray());
            try(var prepared=recovery.prepare(Path.of(entry.file()),PASSWORD.toCharArray())){assertThatThrownBy(()->recovery.restore(prepared,root,true)).hasMessageContaining("instalação está em uso");}
        }
    }
}
