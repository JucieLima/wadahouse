package br.com.wadahouse.service.backup;

import br.com.wadahouse.config.*;
import br.com.wadahouse.service.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BackupSchedulerTest {
    @TempDir Path directory;
    BackupService backups=mock(BackupService.class);SessionService session=mock(SessionService.class);AuthorizationService auth=mock(AuthorizationService.class);
    BackupScheduler scheduler;StoragePaths paths;
    final Instant now=Instant.parse("2026-12-07T14:00:00Z");
    @BeforeEach void setup(){paths=new StoragePaths(new MockEnvironment().withProperty("wadahouse.data-dir",directory.toString()));when(session.isCurrent(1)).thenReturn(true);when(backups.entries()).thenReturn(List.of());scheduler=new BackupScheduler(paths,backups,session,auth,Clock.fixed(now,ZoneOffset.UTC));}
    @AfterEach void close()throws Exception {paths.close();}
    @Test void dpapiProtectsOnlyTheRememberedPasswordAndDetectsChanges(){
        Assumptions.assumeTrue(System.getProperty("os.name").startsWith("Windows"));byte[] plain="Senha de teste fictícia 83!".getBytes(java.nio.charset.StandardCharsets.UTF_8);byte[] protectedValue=WindowsSecret.protect(plain);
        assertThat(protectedValue).isNotEqualTo(plain);assertThat(WindowsSecret.unprotect(protectedValue)).isEqualTo(plain);protectedValue[protectedValue.length/2]^=1;assertThatThrownBy(()->WindowsSecret.unprotect(protectedValue)).isInstanceOf(IllegalStateException.class);
    }
    @Test void disabledScheduleDoesNotAttemptABackup(){scheduler.save(1,false,directory,24,7,new char[0]);scheduler.tick();verify(backups,never()).createAutomatic(any(),any());}
    @Test void missedScheduleRunsOnNextTickWithoutLoginAndDoesNotStorePlaintextPassword()throws Exception {
        Assumptions.assumeTrue(System.getProperty("os.name").startsWith("Windows"));String secret="Senha portátil para teste 75!";char[] characters=secret.toCharArray();scheduler.save(1,true,directory,24,7,characters);assertThat(characters).containsOnly('\0');
        when(backups.createAutomatic(eq(directory),any())).thenReturn(new BackupService.Entry(directory.resolve("WadaHouse-fixture.wbackup").toString(),now,1,"0.9.2","fixture","validated"));
        scheduler.tick();verify(backups).createAutomatic(eq(directory),any());
        assertThat(Files.readString(directory.resolve("backup-schedule.properties"))).doesNotContain(secret);
        assertThat(new String(Files.readAllBytes(directory.resolve("automatic-backup.secret")),java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain(secret);
    }
    @Test void completedRecentBackupDoesNotRunAgain()throws Exception {
        Assumptions.assumeTrue(System.getProperty("os.name").startsWith("Windows"));scheduler.save(1,true,directory,24,7,"Senha de backup para teste 14!".toCharArray());Path file=Files.writeString(directory.resolve("WadaHouse-current.wbackup"),"fixture-ciphertext");when(backups.entries()).thenReturn(List.of(new BackupService.Entry(file.toString(),now.minusSeconds(60),Files.size(file),"0.9.2",BackupArchive.hash(file),"validated")));
        scheduler.tick();verify(backups,never()).createAutomatic(any(),any());
    }
    @Test void retentionNeverDeletesLastUnchangedValidCopyOrUnownedAndChangedFiles()throws Exception {
        Path recent=Files.writeString(directory.resolve("WadaHouse-recent.wbackup"),"recent"),old=Files.writeString(directory.resolve("WadaHouse-old.wbackup"),"old"),changed=Files.writeString(directory.resolve("WadaHouse-changed.wbackup"),"changed"),unknown=Files.writeString(directory.resolve("customer-file.wbackup"),"unknown");
        when(backups.entries()).thenReturn(List.of(new BackupService.Entry(recent.toString(),now,6,"0.9.2",BackupArchive.hash(recent),"validated"),new BackupService.Entry(old.toString(),now.minusSeconds(86400),3,"0.9.2",BackupArchive.hash(old),"validated"),new BackupService.Entry(changed.toString(),now.minusSeconds(172800),3,"0.9.2","0".repeat(64),"validated")));
        scheduler.retain(directory,1);assertThat(recent).exists();assertThat(old).doesNotExist();assertThat(changed).exists();assertThat(unknown).exists();scheduler.retain(directory,0);assertThat(recent).exists();
    }
    @Test void expiredSessionCannotSaveSecretsOrPreferences(){assertThatThrownBy(()->scheduler.save(2,true,directory,24,7,"Senha fictícia 35!".toCharArray())).isInstanceOf(SecurityException.class);assertThat(directory.resolve("backup-schedule.properties")).doesNotExist();assertThat(directory.resolve("automatic-backup.secret")).doesNotExist();}
}
