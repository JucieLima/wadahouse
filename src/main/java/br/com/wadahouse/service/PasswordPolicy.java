package br.com.wadahouse.service;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;

/** Offline product policy. Normalization is only used to compare predictable values, never to hash. */
public final class PasswordPolicy {
    private PasswordPolicy() {}
    private static final Set<String> COMMON=load();
    /** Called while the service graph starts, before JavaFX editors are opened. */
    public static void prepare(){if(COMMON.isEmpty())throw new IllegalStateException("Lista local de senhas indisponível.");}
    private static Set<String> load(){
        try(var input=PasswordPolicy.class.getResourceAsStream("/security/common-passwords.txt")){
            if(input==null)throw new IllegalStateException("Lista local de senhas indisponível.");
            var values=new HashSet<String>();new String(input.readAllBytes(),StandardCharsets.UTF_8).lines().map(PasswordPolicy::canonical).forEach(values::add);
            values.addAll(List.of("senha","password","wadahouse","kimurawada","jiujitsu","administrador","admin","123456789012","abcdefghijkl","qwertyuiop"));
            return Set.copyOf(values);
        }catch(java.io.IOException e){throw new IllegalStateException("Não foi possível carregar a política de senhas.",e);}
    }
    public record Requirements(boolean length,boolean upper,boolean lower,boolean number,boolean special){}
    public static Requirements requirements(String text){
        String s=text==null?"":text;
        return new Requirements(s.codePointCount(0,s.length())>=12,s.codePoints().anyMatch(Character::isUpperCase),s.codePoints().anyMatch(Character::isLowerCase),s.codePoints().anyMatch(Character::isDigit),s.codePoints().anyMatch(c->!Character.isLetterOrDigit(c)&&!Character.isWhitespace(c)&&!Character.isSpaceChar(c)));
    }
    private static String canonical(String value){return Normalizer.normalize(value.toLowerCase(Locale.ROOT),Normalizer.Form.NFD).replaceAll("\\p{M}","").replace('0','o').replace('1','i').replace('3','e').replace('4','a').replace('5','s').replace('7','t').replace('@','a').replace('$','s').replaceAll("[^\\p{L}\\p{N}]","");}
    private static String base(String value){return canonical(value.replaceAll("^[\\p{Punct}\\p{Z}\\d]+|[\\p{Punct}\\p{Z}\\d]+$",""));}
    public static void validate(String text,String username){
        if(text!=null&&text.getBytes(StandardCharsets.UTF_8).length>72)throw new IllegalArgumentException("Use no máximo 72 bytes UTF-8. Reduza a senha sem remover sua diversidade.");
        var r=requirements(text);
        if(!r.length())throw new IllegalArgumentException("Use pelo menos 12 caracteres na nova senha.");
        if(!r.upper()||!r.lower()||!r.number()||!r.special())throw new IllegalArgumentException("Inclua uma letra maiúscula, uma minúscula, um número e um caractere especial (espaço não conta como especial).");
        String normalized=canonical(text),stem=base(text),user=username==null?"":canonical(username);
        String plain=Normalizer.normalize(text.toLowerCase(Locale.ROOT),Normalizer.Form.NFD).replaceAll("\\p{M}","").replaceAll("[^\\p{L}\\p{N}]","");
        boolean trivial=plain.matches("[a-z]{0,3}(0123456789|1234567890|123456789|9876543210|qwertyuiop|abcdefghijkl)[a-z0-9]{0,6}")||plain.matches("[a-z]{0,3}([0-9])\\1{7,}[a-z0-9]{0,4}")
            ||plain.matches("(?:abcdef|qwerty|asdfgh)(?:[0-9]{4,10})");
        if(trivial||COMMON.contains(normalized)||COMMON.contains(stem)||(!user.isEmpty()&&(normalized.equals(user)||stem.equals(user)||(base(username).length()>=3&&stem.equals(base(username)))))
            ||normalized.matches("(?:senha|password|admin|administrador|wadahouse|kimurawada|jiujitsu)[a-z0-9]{0,6}"))
            throw new IllegalArgumentException("Esta senha é previsível ou muito comum. Escolha uma frase pessoal diferente do nome de usuário e do aplicativo.");
    }
}
