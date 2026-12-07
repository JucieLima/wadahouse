package br.com.wadahouse.service;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.AccountProfileRepository;
import br.com.wadahouse.repository.StudentRepository;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AccountProfileService {
    @org.springframework.beans.factory.annotation.Autowired private AcademicTime presentationTime;
    public java.time.ZoneId academyZone(){return presentationTime.zone();}
    public record Snapshot(User user,AccountData data,long revision,long generation,String updatedAt,String graduation,AccountProfileRepository.Photo photo) { }
    private final SessionService session;
    private final AccountProfileRepository profiles;
    private final StudentRepository students;
    private final TransactionTemplate transactions;
    public AccountProfileService(SessionService session,AccountProfileRepository profiles,StudentRepository students,PlatformTransactionManager manager) {
        this.session=session;this.profiles=profiles;this.students=students;transactions=new TransactionTemplate(manager);
    }
    public Snapshot load() {
        synchronized(session) { return transactions.execute(tx -> snapshot()); }
    }
    public long sessionStamp() { return session.currentGeneration(); }
    public boolean isCurrent(long stamp) { return session.isCurrent(stamp); }
    public AccountProfileRepository.Photo loadPhoto(long stamp) {
        synchronized(session) {
            if(!session.isCurrent(stamp)) throw new SecurityException("A sessão mudou. Entre novamente para continuar.");
            return profiles.photo(session.requireUser().id());
        }
    }
    public Snapshot load(long stamp) {
        synchronized(session) {
            if(!session.isCurrent(stamp)) throw new SecurityException("A sessão mudou. Entre novamente para continuar.");
            return load();
        }
    }
    private Snapshot snapshot() {
        User user=session.requireUser();var row=profiles.read(user.id());
        String graduation=user.studentId()==null?"Sem vínculo acadêmico":students.find(user.studentId())
            .map(s -> s.belt()==null?"Graduação não informada":s.belt().toString()).orElse("Sem vínculo acadêmico");
        return new Snapshot(user,row.data(),row.revision(),session.generation(),row.updatedAt(),graduation,profiles.photo(user.id()));
    }
    /** A sessão é revalidada no serviço e mantida estável durante toda a transação. */
    public Snapshot save(long generation,long revision,AccountData input) {
        synchronized(session) {
            if(session.generation()!=generation) throw new SecurityException("A sessão mudou. Reabra Minha conta antes de salvar.");
            return transactions.execute(tx -> {
                var current=snapshot();
                if(current.user().passwordChangeRequired()) throw new IllegalStateException("Defina sua senha pessoal na aba Segurança antes de editar os dados.");
                AccountData submitted=input;
                if(submitted!=null&&current.user().role()==Role.STUDENT&&current.user().studentId()!=null){
                    String academicName=students.find(current.user().studentId()).orElseThrow(()->new IllegalArgumentException("O cadastro acadêmico vinculado não foi encontrado.")).fullName();
                    submitted=new AccountData(academicName,input.email(),input.phone(),input.birthDate(),input.postalCode(),input.street(),input.number(),input.complement(),input.neighborhood(),input.city(),input.state(),input.weight(),input.emergencyName(),input.emergencyPhone());
                }
                var errors=validate(submitted);
                if(!errors.isEmpty()) throw new IllegalArgumentException(String.join("\n",errors.values()));
                AccountData d=clean(submitted);
                String address=current.user().profile().address();
                if(!addressFields(d).equals(addressFields(current.data()))) {
                    address=String.join(", ",addressFields(d).stream().filter(s -> !s.isBlank()).toList());
                }
                String emergency=current.user().profile().emergencyContact();
                if(!d.emergencyName().equals(current.data().emergencyName()) || !d.emergencyPhone().equals(current.data().emergencyPhone()))
                    emergency=String.join(" • ",java.util.stream.Stream.of(d.emergencyName(),d.emergencyPhone()).filter(s -> !s.isEmpty()).toList());
                if(!profiles.update(current.user().id(),revision,d,address,emergency))
                    throw new IllegalStateException("Este cadastro foi alterado em outra tela. Seus campos foram mantidos. Cancele as alterações para recarregar os dados atuais antes de tentar novamente.");
                return snapshot();
            });
        }
    }
    /** Foto é uma operação independente: não salva nem sobrescreve o formulário pessoal. */
    public AccountProfileRepository.Photo savePhoto(long stamp,long revision,java.nio.file.Path file) {
        byte[] image=readPhoto(file);
        synchronized(session) {
            if(!session.isCurrent(stamp))throw new SecurityException("A sessão mudou. Reabra Minha conta antes de trocar a foto.");
            return transactions.execute(tx->{
                var user=session.requireUser();
                if(user.passwordChangeRequired())throw new IllegalStateException("Defina sua senha pessoal na aba Segurança antes de trocar a foto.");
                if(!profiles.savePhoto(user.id(),revision,image))throw new IllegalStateException("A foto foi alterada em outra tela. Reabra Minha conta para carregar a foto atual antes de tentar novamente.");
                return profiles.photo(user.id());
            });
        }
    }
    private byte[] readPhoto(java.nio.file.Path file) {
        try {
            if(java.nio.file.Files.size(file)>5*1024*1024)throw new IllegalArgumentException("Escolha uma imagem PNG ou JPEG de até 5 MB.");
            byte[] input;
            try(var source=java.nio.file.Files.newInputStream(file)){input=source.readNBytes(5*1024*1024+1);}
            if(input.length>5*1024*1024)throw new IllegalArgumentException("Escolha uma imagem de até 5 MB.");
            try(var stream=javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(input))) {
                var readers=javax.imageio.ImageIO.getImageReaders(stream);
                if(!readers.hasNext())throw new IllegalArgumentException("Não foi possível abrir a imagem. Escolha um arquivo PNG ou JPEG válido.");
                var reader=readers.next();
                try {
                    String format=reader.getFormatName();
                    if(!format.equalsIgnoreCase("png")&&!format.equalsIgnoreCase("jpeg"))throw new IllegalArgumentException("Escolha uma imagem PNG ou JPEG.");
                    reader.setInput(stream);
                    int width=reader.getWidth(0),height=reader.getHeight(0);
                    if(width<=0||height<=0||(long)width*height>12000000)throw new IllegalArgumentException("Escolha uma imagem de até 12 megapixels.");
                    var original=reader.read(0);
                    var square=new java.awt.image.BufferedImage(512,512,java.awt.image.BufferedImage.TYPE_INT_ARGB);
                    var graphics=square.createGraphics();
                    try {
                        graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                        int side=Math.min(width,height),x=(width-side)/2,y=(height-side)/2;
                        graphics.drawImage(original,0,0,512,512,x,y,x+side,y+side,null);
                    } finally {graphics.dispose();}
                    var output=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(square,"png",output);return output.toByteArray();
                } finally {reader.dispose();}
            }
        } catch(java.io.IOException ex) {throw new IllegalArgumentException("Não foi possível ler a foto. Verifique o arquivo e escolha outra imagem PNG ou JPEG.",ex);}
    }
    private static List<String> addressFields(AccountData d) {return List.of(d.street(),d.number(),d.complement(),d.neighborhood(),d.city(),d.state(),d.postalCode());}
    private static String trim(String s) { return s==null?"":s.strip(); }
    private static AccountData clean(AccountData d) {
        return new AccountData(trim(d.name()),trim(d.email()),trim(d.phone()),trim(d.birthDate()),trim(d.postalCode()),trim(d.street()),trim(d.number()),trim(d.complement()),trim(d.neighborhood()),trim(d.city()),trim(d.state()).toUpperCase(Locale.ROOT),trim(d.weight()).replace(',','.'),trim(d.emergencyName()),trim(d.emergencyPhone()));
    }
    /** Validação pura compartilhada com a interface; a persistência sempre a repete. */
    public static Map<String,String> validate(AccountData raw) {
        var errors=new LinkedHashMap<String,String>();
        if(raw==null) {errors.put("name","Informe os dados do perfil.");return errors;}
        var d=clean(raw);
        if(d.name().isBlank() || d.name().length()>150) errors.put("name","Informe seu nome completo, com até 150 caracteres.");
        if(!d.email().isEmpty() && (d.email().length()>254 || !d.email().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))) errors.put("email","Informe um e-mail válido, como nome@dominio.com.br.");
        phone(errors,"phone",d.phone()); phone(errors,"emergencyPhone",d.emergencyPhone());
        if(!d.birthDate().isEmpty()) try {if(LocalDate.parse(d.birthDate()).isAfter(LocalDate.now())) throw new IllegalArgumentException();}
            catch(RuntimeException ex) {errors.put("birthDate","Informe uma data de nascimento válida, que não esteja no futuro.");}
        if(!d.postalCode().isEmpty() && !d.postalCode().matches("\\d{5}-?\\d{3}")) errors.put("postalCode","Complete o CEP com os 8 números.");
        if(!d.state().isEmpty() && !Set.of("AC","AL","AP","AM","BA","CE","DF","ES","GO","MA","MT","MS","MG","PA","PB","PR","PE","PI","RJ","RN","RS","RO","RR","SC","SP","SE","TO").contains(d.state())) errors.put("state","Selecione uma UF válida.");
        if(addressFields(d).stream().anyMatch(s -> !s.isBlank())) {
            if(d.street().isBlank()) errors.put("street","Informe o logradouro para registrar o endereço estruturado.");
            if(d.city().isBlank()) errors.put("city","Informe a cidade do endereço.");
            if(d.state().isBlank()) errors.put("state","Selecione a UF do endereço.");
        }
        limits(errors,"street",d.street(),200);limits(errors,"number",d.number(),20);limits(errors,"complement",d.complement(),150);
        limits(errors,"neighborhood",d.neighborhood(),100);limits(errors,"city",d.city(),100);limits(errors,"emergencyName",d.emergencyName(),150);
        if(!d.weight().isEmpty()) try {
            var weight=new java.math.BigDecimal(d.weight());
            if(!d.weight().matches("\\d{1,3}(\\.\\d{1,2})?") || weight.signum()<=0 || weight.compareTo(new java.math.BigDecimal("500"))>0) throw new IllegalArgumentException();
        } catch(RuntimeException ex) {errors.put("weight","Informe um peso maior que zero e até 500 kg, com até 2 casas decimais, ou deixe vazio.");}
        return Collections.unmodifiableMap(errors);
    }
    private static void phone(Map<String,String> errors,String key,String phone) {
        int digits=phone.replaceAll("\\D","").length();
        if(!phone.isEmpty() && (!phone.matches("[+()0-9 .-]+") || phone.length()>30 || digits<7 || digits>15))
            errors.put(key,"Complete o telefone com DDD. Outros formatos aceitam de 7 a 15 números, incluindo o código do país.");
    }
    private static void limits(Map<String,String> errors,String key,String value,int length) {
        if(value.length()>length) errors.put(key,"Use até "+length+" caracteres neste campo.");
    }
}
