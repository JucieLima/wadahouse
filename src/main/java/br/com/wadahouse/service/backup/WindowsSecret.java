package br.com.wadahouse.service.backup;

import com.sun.jna.*;
import com.sun.jna.win32.StdCallLibrary;
import java.util.*;

/** DPAPI CurrentUser, used only to remember an explicitly supplied automatic-backup password. */
public final class WindowsSecret {
    public static class Blob extends Structure {
        public int size;public Pointer data;
        @Override protected java.util.List<String> getFieldOrder(){return java.util.List.of("size","data");}
        public Blob(){}
        Blob(byte[] bytes){size=bytes.length;data=new Memory(Math.max(1,bytes.length));data.write(0,bytes,0,bytes.length);write();}
    }
    interface Crypt extends StdCallLibrary {
        Crypt INSTANCE=(Crypt)Native.loadLibrary("Crypt32",Crypt.class);
        boolean CryptProtectData(Blob input,Pointer description,Pointer entropy,Pointer reserved,Pointer prompt,int flags,Blob output);
        boolean CryptUnprotectData(Blob input,Pointer description,Pointer entropy,Pointer reserved,Pointer prompt,int flags,Blob output);
    }
    interface Kernel extends StdCallLibrary {
        Kernel INSTANCE=(Kernel)Native.loadLibrary("Kernel32",Kernel.class);Pointer LocalFree(Pointer pointer);
    }
    private WindowsSecret(){}
    public static byte[] protect(byte[] value){return crypt(true,value);}
    public static byte[] unprotect(byte[] value){return crypt(false,value);}
    private static byte[] crypt(boolean protect,byte[] value){
        if(!System.getProperty("os.name").startsWith("Windows"))throw new IllegalStateException("Backups automáticos com segredo salvo exigem DPAPI do Windows. O backup manual por senha permanece disponível.");
        Blob input=new Blob(value),output=new Blob();
        try{
            boolean ok=protect?Crypt.INSTANCE.CryptProtectData(input,null,null,null,null,1,output):Crypt.INSTANCE.CryptUnprotectData(input,null,null,null,null,1,output);
            if(!ok)throw new IllegalStateException("Não foi possível acessar o segredo de backup desta conta Windows. Informe novamente a senha de recuperação nas configurações.");
            output.read();if(output.size<1||output.size>65536)throw new IllegalStateException("Segredo protegido inválido.");return output.data.getByteArray(0,output.size);
        }finally{input.data.clear(input.size);if(output.data!=null){output.data.clear(Math.max(0,output.size));Kernel.INSTANCE.LocalFree(output.data);}}
    }
}
