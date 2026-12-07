package br.com.wadahouse.bootstrap;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.*;
import java.util.*;

/** JDK-only trust check, usable BEFORE PropertiesLauncher adds any external JAR. */
public final class SdkInstallation {
    public static final String JAR_SHA256="1792f3c8aa359c244ac45049f7838642eaba661c731d8e60b1d72b7b19eae474";
    public static final Set<String> DLL_HASHES=Set.of("76b4e5d43b69e5da3b7cfffc9ff3c575fc288f761fd00fe3abc89f1cd0333a5f","e9ddfff1f7476fe4039f08ec501bc22f8d0b0d8fbb4357a5a23dbef67a336702","c3aa94c0552eaac441f4f815849f3f87e8de29ae7469562019abf64834b53f60");
    public record Status(boolean available,Path directory,String message) { }
    private SdkInstallation(){}
    public static Path directory(){return Path.of(System.getenv().getOrDefault("ProgramFiles","C:\\Program Files"),"WadaHouse-SDK/ControlId/1.7.0").toAbsolutePath().normalize();}
    public static Status inspect(){return inspect(directory());}
    public static Status inspect(Path root){
        try{
            if(!Files.isDirectory(root))return new Status(false,root,"SDK externo não instalado. Use Instalar SDK em Dispositivos biométricos.");
            var allowed=administrators(root);Set<AclEntryPermission> writes=EnumSet.of(AclEntryPermission.WRITE_DATA,AclEntryPermission.APPEND_DATA,AclEntryPermission.WRITE_ACL,AclEntryPermission.WRITE_OWNER,AclEntryPermission.DELETE,AclEntryPermission.DELETE_CHILD);
            for(Path p:List.of(root.getParent().getParent(),root.getParent(),root,root.resolve("native"),root.resolve("CIDBio.jar"),root.resolve("native/cidbio.dll"))){
                if(Files.isSymbolicLink(p)||!p.toRealPath().equals(p.toAbsolutePath().normalize())||!allowed.contains(Files.getOwner(p)))throw new IOException();
                var acl=Files.getFileAttributeView(p,AclFileAttributeView.class);if(acl==null)throw new IOException();
                if(acl.getAcl().stream().anyMatch(e->e.type()==AclEntryType.ALLOW&&!allowed.contains(e.principal())&&e.permissions().stream().anyMatch(writes::contains)))throw new IOException();
            }
            if(!JAR_SHA256.equals(hash(root.resolve("CIDBio.jar")))||!DLL_HASHES.contains(hash(root.resolve("native/cidbio.dll"))))throw new IOException();
            byte[] pe=new byte[4096];int count;try(var in=Files.newInputStream(root.resolve("native/cidbio.dll"))){count=in.readNBytes(pe,0,pe.length);}
            var bytes=ByteBuffer.wrap(pe).order(ByteOrder.LITTLE_ENDIAN);int offset=bytes.getInt(60);
            if(count<64||pe[0]!='M'||pe[1]!='Z'||offset<0||offset>count-6||bytes.getInt(offset)!=0x4550||Short.toUnsignedInt(bytes.getShort(offset+4))!=0x8664)throw new IOException();
            return new Status(true,root,"SDK 1.7.0 x64 presente; hashes conhecidos e diretório protegido contra escrita de usuários comuns.");
        }catch(Exception failure){return new Status(false,root,"SDK ausente, incompatível, alterado ou com permissões inseguras. Reinstale pela ação assistida; nenhum componente externo será carregado.");}
    }
    private static Set<UserPrincipal> administrators(Path path)throws IOException,InterruptedException {
        String command="[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);foreach($s in @('S-1-5-18','S-1-5-32-544')){([Security.Principal.SecurityIdentifier]::new($s)).Translate([Security.Principal.NTAccount]).Value}";
        var process=new ProcessBuilder(Path.of(System.getenv("SystemRoot"),"System32/WindowsPowerShell/v1.0/powershell.exe").toString(),"-NoProfile","-NonInteractive","-Command",command).redirectErrorStream(true).start();
        String output=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);if(process.waitFor()!=0)throw new IOException();
        var allowed=new HashSet<UserPrincipal>();for(String line:output.split("\\R"))if(!line.isBlank())allowed.add(path.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName(line.strip()));if(allowed.size()!=2)throw new IOException();return allowed;
    }
    public static String hash(Path path)throws IOException {try(var in=Files.newInputStream(path)){var digest=MessageDigest.getInstance("SHA-256");byte[] bytes=new byte[65536];for(int n;(n=in.read(bytes))!=-1;)digest.update(bytes,0,n);return HexFormat.of().formatHex(digest.digest());}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
