package br.com.wadahouse.service.backup;

import java.nio.file.*;
import java.io.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;

class BackupCodecTest {
    @TempDir Path directory;
    static final char[] PASSWORD="Senha exclusiva de backup 83!".toCharArray();
    Path encrypted(byte[] content)throws Exception {Path plain=directory.resolve(UUID.randomUUID()+".zip"),out=directory.resolve(UUID.randomUUID()+".wbackup");Files.write(plain,content);BackupCodec.encrypt(plain,out,PASSWORD);return out;}
    @ParameterizedTest @ValueSource(ints={0,1,1048576,1048577,2200000}) void portableAuthenticatedEnvelopeHandlesChunkBoundaries(int bytes)throws Exception {
        byte[] original=new byte[bytes];new java.security.SecureRandom().nextBytes(original);Path encrypted=encrypted(original),decoded=directory.resolve("decoded");BackupCodec.decrypt(encrypted,decoded,PASSWORD);assertThat(Files.readAllBytes(decoded)).isEqualTo(original);
    }
    @Test void samePayloadUsesIndependentSaltAndCiphertext()throws Exception {byte[] plain="Dados fictícios protegidos".getBytes(java.nio.charset.StandardCharsets.UTF_8);Path a=encrypted(plain),b=encrypted(plain);assertThat(Files.readAllBytes(a)).isNotEqualTo(Files.readAllBytes(b));assertThat(new String(Files.readAllBytes(a),java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("Dados fictícios");}
    @Test void wrongPasswordDoesNotLeavePlaintext()throws Exception {Path file=encrypted(new byte[20]),out=directory.resolve("wrong");assertThatThrownBy(()->BackupCodec.decrypt(file,out,"Senha diferente 74!".toCharArray())).isInstanceOf(IOException.class);assertThat(out).doesNotExist();}
    @ParameterizedTest @ValueSource(ints={20,44,52,80}) void changesToAuthenticatedHeaderOrderingAndCiphertextAreRejected(int position)throws Exception {
        Path file=encrypted(new byte[128]);byte[] data=Files.readAllBytes(file);data[position]^=1;Files.write(file,data);Path out=directory.resolve("changed");assertThatThrownBy(()->BackupCodec.decrypt(file,out,PASSWORD)).isInstanceOf(IOException.class);assertThat(out).doesNotExist();
    }
    @Test void missingAuthenticatedEndMarkerIsRejected()throws Exception {Path file=encrypted(new byte[128]);byte[] bytes=Files.readAllBytes(file);Files.write(file,Arrays.copyOf(bytes,bytes.length-24));Path out=directory.resolve("truncated");assertThatThrownBy(()->BackupCodec.decrypt(file,out,PASSWORD)).isInstanceOf(IOException.class);assertThat(out).doesNotExist();}
    @Test void trailingDataIsRejected()throws Exception {Path file=encrypted(new byte[128]);Files.write(file,new byte[]{1},StandardOpenOption.APPEND);assertThatThrownBy(()->BackupCodec.decrypt(file,directory.resolve("trailing"),PASSWORD)).hasMessageContaining("excedentes");}
    @Test void weakOrMissingPasswordDoesNotPublishAFile()throws Exception {Path plain=Files.writeString(directory.resolve("plain"),"fixture");Path target=directory.resolve("weak");assertThatThrownBy(()->BackupCodec.encrypt(plain,target,"curta".toCharArray())).isInstanceOf(IllegalArgumentException.class);assertThat(target).doesNotExist();}
}
