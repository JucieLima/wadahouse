package br.com.wadahouse.config;

import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;

class InstallationLockTest {
    @TempDir Path root;
    @BeforeEach void secureFixture()throws Exception {
        var acl=Files.getFileAttributeView(root,java.nio.file.attribute.AclFileAttributeView.class);
        if(acl!=null)acl.setAcl(java.util.List.of(java.nio.file.attribute.AclEntry.newBuilder().setType(java.nio.file.attribute.AclEntryType.ALLOW).setPrincipal(Files.getOwner(root)).setPermissions(java.nio.file.attribute.AclEntryPermission.values()).setFlags(java.nio.file.attribute.AclEntryFlag.DIRECTORY_INHERIT,java.nio.file.attribute.AclEntryFlag.FILE_INHERIT).build()));
    }
    MockEnvironment environment(){
        var env=new MockEnvironment().withProperty("wadahouse.data-dir",root.toString()).withProperty("wadahouse.biometric.enabled","true");
        env.setActiveProfiles("production");return env;
    }
    @Test void sameJvmCollisionIsBusyAndCloseIsIdempotent()throws Exception {
        var first=new InstallationLock(root);
        try{assertThatThrownBy(()->new InstallationLock(root)).isInstanceOfSatisfying(InstallationLock.Failure.class,e->{
            assertThat(e.reason()).isEqualTo(InstallationLock.Reason.BUSY);assertThat(e.getCause()).isInstanceOf(java.nio.channels.OverlappingFileLockException.class);
        });}finally{first.close();first.close();}
        try(var reopened=new InstallationLock(root)){assertThat(reopened).isNotNull();}
    }
    @Test void independentJvmIsBlockedAndCanRestart()throws Exception {
        try(var first=new InstallationLock(root)){assertThat(child()).isEqualTo(4);}
        assertThat(child()).isZero();
    }
    int child()throws Exception {
        var process=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java.exe").toString(),"-cp",System.getProperty("java.class.path"),Probe.class.getName(),root.toString()).redirectErrorStream(true).start();
        try{assertThat(process.waitFor(20,TimeUnit.SECONDS)).isTrue();return process.exitValue();}finally{if(process.isAlive())process.destroyForcibly();}
    }
    public static class Probe {
        public static void main(String[] args)throws Exception {
            try(var lock=new InstallationLock(Path.of(args[0]))){System.exit(0);}
            catch(InstallationLock.Failure e){System.exit(e.reason()==InstallationLock.Reason.BUSY?4:5);}
        }
    }
    @Test void missingDirectoryIsStorageFailureWithCause(){
        assertThatThrownBy(()->new InstallationLock(root.resolve("missing"))).isInstanceOfSatisfying(InstallationLock.Failure.class,e->{
            assertThat(e.reason()).isEqualTo(InstallationLock.Reason.STORAGE);assertThat(e.getCause()).isInstanceOf(NoSuchFileException.class);
            assertThat(StartupFailure.message(new RuntimeException(e))).contains("abrir o bloqueio").doesNotContain("está em uso");
        });
    }
    @Test void windowsReadOnlyFileIsPermissionFailureNotBusy()throws Exception {
        Assumptions.assumeTrue(System.getProperty("os.name").startsWith("Windows"));
        Path file=Files.createFile(root.resolve("biometric-installation.lock"));Files.setAttribute(file,"dos:readonly",true);
        try{assertThatThrownBy(()->new InstallationLock(root)).isInstanceOfSatisfying(InstallationLock.Failure.class,e->{
            assertThat(e.reason()).isEqualTo(InstallationLock.Reason.PERMISSION);assertThat(e.getCause()).isInstanceOf(AccessDeniedException.class);
        });}finally{Files.setAttribute(file,"dos:readonly",false);}
    }
    @Test void biometricCollisionPrecedesAnyDatabaseAllocationAndReleasesPrimaryLock()throws Exception {
        Path config=Files.createDirectories(root.resolve("config"));
        try(var external=new InstallationLock(config)){
            assertThatThrownBy(()->new StoragePaths(environment())).hasRootCauseInstanceOf(java.nio.channels.OverlappingFileLockException.class);
            assertThat(root.resolve("database/wadahouse.db")).doesNotExist();
            try(var primary=new InstallationLock(root,"installation.lock")){assertThat(primary).isNotNull();}
        }
        try(var paths=new StoragePaths(environment())){
            assertThat(paths.markerState()).isEqualTo("PENDING");
            assertThatThrownBy(()->new InstallationLock(config)).isInstanceOf(InstallationLock.Failure.class);
        }
        try(var paths=new StoragePaths(environment())){assertThat(paths.markerState()).isEqualTo("PENDING");}
    }
    @Test void preflightFailureReleasesBothLocks()throws Exception {
        Files.createDirectories(root.resolve("config"));Files.writeString(root.resolve("config/unknown.txt"),"preserve");
        assertThatThrownBy(()->new StoragePaths(environment())).isInstanceOf(IllegalStateException.class);
        try(var primary=new InstallationLock(root,"installation.lock");var biometric=new InstallationLock(root.resolve("config"))){
            assertThat(Files.readString(root.resolve("config/unknown.txt"))).isEqualTo("preserve");
        }
    }
}
