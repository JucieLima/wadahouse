package br.com.wadahouse;

import br.com.wadahouse.model.Student;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.biometric.BiometricKeyFiles;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;

class ServiceFixtureIsolationTest {
    @TempDir Path directory;
    @Test void separateGraphsKeepDataKeysAndRealRollbackIsolated() {
        String previous=System.getProperty("wadahouse.biometric.key-file");
        Path first=directory.resolve("first"),second=directory.resolve("second");
        try{
            TestSupport.biometricKey(first);
            try(var a=TestSupport.start(first)){
                TestSupport.loginDeveloper(a);var students=a.getBean(StudentService.class);
                students.save(new Student(null,"Somente na primeira fixture","","",null,null,null,true));
                TestSupport.biometricKey(second);
                try(var b=TestSupport.start(second)){
                    TestSupport.loginDeveloper(b);
                    assertThat(b.getBean(StudentService.class).search("",null)).isEmpty();
                    assertThat(students.search("",null)).hasSize(1);
                    assertThat(a.getBean(BiometricKeyFiles.class).activePath()).isEqualTo(first.resolve("test-only-biometric.key"));
                    assertThat(b.getBean(BiometricKeyFiles.class).activePath()).isEqualTo(second.resolve("test-only-biometric.key"));
                    a.getBean(br.com.wadahouse.service.biometric.TemplateCipher.class).checkKey();
                }
                new TransactionTemplate(a.getBean(PlatformTransactionManager.class)).executeWithoutResult(tx->{
                    students.save(new Student(null,"Cadastro que será revertido","","",null,null,null,true));tx.setRollbackOnly();
                });
                assertThat(students.search("",null)).hasSize(1);
                assertThat(a.getBean(JdbcTemplate.class).queryForObject("PRAGMA foreign_keys",Integer.class)).isEqualTo(1);
                assertThat(a.getBean(JdbcTemplate.class).queryForObject("PRAGMA journal_mode",String.class)).isEqualToIgnoringCase("wal");
                assertThat(a.getBeanFactory().containsSingleton("accessRecoveryService")).isFalse();
            }
        }finally{if(previous==null)System.clearProperty("wadahouse.biometric.key-file");else System.setProperty("wadahouse.biometric.key-file",previous);}
    }
}
