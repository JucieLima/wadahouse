package br.com.wadahouse.config;
import br.com.wadahouse.bootstrap.SdkInstallation;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;
class SecureStorageTest {
 @TempDir Path temp;
 @Test void rootIsSecuredBeforeLoggingCanAllocateIt()throws Exception{
  Path root=temp.resolve("before-logging");var env=new org.springframework.core.env.StandardEnvironment();env.setActiveProfiles("production");env.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("isolated",Map.of("wadahouse.data-dir",root.toString())));
  new SecureStorageEnvironment().postProcessEnvironment(env,new org.springframework.boot.SpringApplication());assertThat(root).isDirectory();SecureStorage.check(root);assertThat(root.resolve("database")).doesNotExist();
 }
 @Test void newRootIsPrivateAndGenericReadIsRejectedWithoutChangingExistingAcl()throws Exception{
  Path root=temp.resolve("data");SecureStorage.ensureRoot(root);SecureStorage.check(root);
  var view=Files.getFileAttributeView(root,AclFileAttributeView.class);if(view==null)return;
  String sidName=new String(new ProcessBuilder("powershell.exe","-NoProfile","-NonInteractive","-Command","[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);([Security.Principal.SecurityIdentifier]::new('S-1-5-32-545')).Translate([Security.Principal.NTAccount]).Value").start().getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).strip();
  var user=root.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName(sidName);var acl=new ArrayList<>(view.getAcl());acl.add(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(user).setPermissions(AclEntryPermission.READ_DATA).build());view.setAcl(acl);
  assertThatThrownBy(()->SecureStorage.ensureRoot(root)).hasMessageContaining("Permissões NTFS inadequadas");assertThat(view.getAcl()).containsAll(acl);
 }
 @Test void untrustedUserOwnedSdkCannotBeLoadedEvenBeforeCheckingItsBytes()throws Exception{
  Path sdk=temp.resolve("sdk/ControlId/1.7.0");Files.createDirectories(sdk);var status=SdkInstallation.inspect(sdk);assertThat(status.available()).isFalse();assertThat(status.message()).contains("nenhum componente externo");
 }
 @Test void absentSdkDoesNotCreateAnything(){Path sdk=temp.resolve("absent");assertThat(SdkInstallation.inspect(sdk).available()).isFalse();assertThat(sdk).doesNotExist();}
}
