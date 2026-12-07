package br.com.wadahouse.service.backup;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;

class BackupArchiveTest {
    @TempDir Path directory;
    Path malicious(String name,String version)throws Exception {
        var manifest=new Properties();manifest.setProperty("format","1");manifest.setProperty("application",version);manifest.setProperty("created","2026-12-01T00:00:00Z");manifest.setProperty("count","3");
        Path zip=directory.resolve(UUID.randomUUID()+".zip");
        try(var out=new ZipOutputStream(Files.newOutputStream(zip))){
            int index=0;for(String entry:List.of(name,"database/wadahouse.db","security/biometric.key")){
                manifest.setProperty("file."+index+".name",entry);manifest.setProperty("file."+index+".size","1");manifest.setProperty("file."+index+".sha256","0".repeat(64));index++;
                out.putNextEntry(new ZipEntry(entry));out.write(0);out.closeEntry();
            }
            out.putNextEntry(new ZipEntry("manifest.properties"));manifest.store(out,"fixture");out.closeEntry();
        }return zip;
    }
    @ParameterizedTest @ValueSource(strings={"../escape","uploads/../../escape","C:/escape","/escape","uploads\\escape","uploads/./escape"})
    void untrustedPathsCannotEscapeProtectedRecovery(String name)throws Exception {
        Path stage=Files.createDirectory(directory.resolve("stage"));Path archive=malicious(name,"0.9.2");assertThatThrownBy(()->BackupArchive.validate(archive,stage)).isInstanceOf(java.io.IOException.class);assertThat(directory.resolve("escape")).doesNotExist();
    }
    @Test void newerVersionCannotBeRestoredSilently()throws Exception {Path archive=malicious("config/installation.properties","999.0.0");assertThatThrownBy(()->BackupArchive.validate(archive,Files.createDirectory(directory.resolve("stage")))).hasMessageContaining("mais recente");}
}
