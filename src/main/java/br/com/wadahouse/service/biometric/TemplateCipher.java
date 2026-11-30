package br.com.wadahouse.service.biometric;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import org.springframework.stereotype.Component;

/** Key is supplied by the operator outside SQLite and source control. Never generates a replacement key. */
@Component
public class TemplateCipher {
    private final SecureRandom random = new SecureRandom();
    private final BiometricKeyFiles files;
    public TemplateCipher() { this(new BiometricKeyFiles(br.com.wadahouse.config.DataDirectory.resolve(System.getProperty("wadahouse.data-dir","")))); }
    @org.springframework.beans.factory.annotation.Autowired
    public TemplateCipher(BiometricKeyFiles files) { this.files=files; }
    public BiometricKeyFiles files() { return files; }
    private byte[] key() {
        return files.load();
    }
    public void checkKey() { byte[] value=key(); Arrays.fill(value,(byte)0); }
    public byte[] encrypt(String value, String context) { return crypt(true, value.getBytes(StandardCharsets.UTF_8), context); }
    public String decrypt(byte[] value, String context) {
        byte[] plain=crypt(false,value,context);
        try { return new String(plain,StandardCharsets.UTF_8); }
        finally { Arrays.fill(plain,(byte)0); }
    }
    public String decryptWithKey(byte[] value,String context,Path candidate) {
        byte[] plain=crypt(false,value,context,files.load(candidate));
        try{return new String(plain,StandardCharsets.UTF_8);}finally{Arrays.fill(plain,(byte)0);}
    }
    public byte[] encryptWithKey(String value,String context,Path candidate) { return crypt(true,value.getBytes(StandardCharsets.UTF_8),context,files.load(candidate)); }
    private byte[] crypt(boolean encrypt, byte[] value, String context) {
        return crypt(encrypt,value,context,key());
    }
    private byte[] crypt(boolean encrypt, byte[] value,String context,byte[] secret) {
        try {
            byte[] nonce = encrypt ? new byte[12] : Arrays.copyOf(value,12);
            if(encrypt) random.nextBytes(nonce);
            var cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(encrypt?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,new SecretKeySpec(secret,"AES"),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] result=cipher.doFinal(encrypt?value:Arrays.copyOfRange(value,12,value.length));
            if(!encrypt)return result;
            byte[] envelope=Arrays.copyOf(nonce,nonce.length+result.length);
            System.arraycopy(result,0,envelope,nonce.length,result.length);return envelope;
        } catch(Exception e) { throw new IllegalStateException("Não foi possível validar a proteção do template biométrico. Confira a chave e a integridade do banco."); }
        finally { Arrays.fill(secret,(byte)0); if(encrypt)Arrays.fill(value,(byte)0); }
    }
    public static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch(NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 indisponível."); }
    }
}
