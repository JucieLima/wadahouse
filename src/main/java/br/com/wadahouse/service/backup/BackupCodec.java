package br.com.wadahouse.service.backup;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/** WADABAK2/v1: bounded authenticated AES-GCM chunks, plus an authenticated end marker. */
public final class BackupCodec {
    private static final byte[] MAGIC="WADABAK2".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    private static final int ITERATIONS=600_000,CHUNK=1024*1024,HEADER=44;
    private BackupCodec(){}
    private static byte[] key(char[] password,byte[] salt)throws GeneralSecurityException {
        var spec=new PBEKeySpec(password,salt,ITERATIONS,256);
        try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}finally{spec.clearPassword();}
    }
    private static byte[] crypt(boolean encrypt,byte[] key,byte[] header,int index,int length,byte[] input,int count)throws GeneralSecurityException {
        byte[] nonce=Arrays.copyOfRange(header,32,44);ByteBuffer.wrap(nonce).putInt(8,index);
        var cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(encrypt?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
        cipher.updateAAD(header);cipher.updateAAD(ByteBuffer.allocate(8).putInt(index).putInt(length).array());
        return cipher.doFinal(input,0,count);
    }
    public static void encrypt(Path plain,Path encrypted,char[] password)throws IOException {
        if(password==null||password.length<12)throw new IllegalArgumentException("Defina uma senha de backup com pelo menos 12 caracteres; guarde-a fora deste computador.");
        byte[] header=new byte[HEADER],salt=new byte[16],key=null,buffer=new byte[CHUNK];
        new SecureRandom().nextBytes(salt);System.arraycopy(MAGIC,0,header,0,8);
        ByteBuffer.wrap(header).putInt(8,1).putInt(12,ITERATIONS);System.arraycopy(salt,0,header,16,16);
        byte[] nonce=new byte[12];new SecureRandom().nextBytes(nonce);System.arraycopy(nonce,0,header,32,12);
        try(var in=Files.newInputStream(plain);var out=new DataOutputStream(Files.newOutputStream(encrypted,StandardOpenOption.CREATE_NEW))){
            key=key(password,salt);out.write(header);int index=0;
            for(;;){int n=in.readNBytes(buffer,0,buffer.length);byte[] cipher=crypt(true,key,header,index,n,buffer,n);out.writeInt(index++);out.writeInt(n);out.write(cipher);Arrays.fill(cipher,(byte)0);if(n==0)break;}
        }catch(GeneralSecurityException e){throw new IOException("Não foi possível proteger o backup.",e);}
        finally{if(key!=null)Arrays.fill(key,(byte)0);Arrays.fill(buffer,(byte)0);Arrays.fill(salt,(byte)0);}
    }
    public static void decrypt(Path encrypted,Path plain,char[] password)throws IOException {
        byte[] key=null,buffer=new byte[CHUNK+16];boolean complete=false;
        try(var in=new DataInputStream(Files.newInputStream(encrypted));var out=Files.newOutputStream(plain,StandardOpenOption.CREATE_NEW)){
            byte[] header=in.readNBytes(HEADER);
            if(header.length!=HEADER||!Arrays.equals(MAGIC,Arrays.copyOf(header,8))||ByteBuffer.wrap(header).getInt(8)!=1||ByteBuffer.wrap(header).getInt(12)!=ITERATIONS)throw new IOException("Formato de backup incompatível.");
            key=key(password,Arrays.copyOfRange(header,16,32));int expected=0;long total=0;
            for(;;){
                int index=in.readInt(),n=in.readInt();
                if(index!=expected++||n<0||n>CHUNK||(total+=n)>16L*1024*1024*1024)throw new IOException("Estrutura de backup inválida.");
                in.readFully(buffer,0,n+16);byte[] decoded=crypt(false,key,header,index,n,buffer,n+16);
                try{out.write(decoded);}finally{Arrays.fill(decoded,(byte)0);}
                if(n==0){if(in.read()!=-1)throw new IOException("Dados excedentes no backup.");complete=true;break;}
            }
        }catch(GeneralSecurityException|EOFException e){throw new IOException("Senha incorreta ou backup incompleto/adulterado. Nenhum ambiente foi restaurado.");}
        finally{if(key!=null)Arrays.fill(key,(byte)0);Arrays.fill(buffer,(byte)0);if(!complete)Files.deleteIfExists(plain);}
    }
}
