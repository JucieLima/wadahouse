package br.com.wadahouse.service;

import br.com.wadahouse.model.AcademyData;
import br.com.wadahouse.model.Permission;
import br.com.wadahouse.repository.AcademySettingsRepository;
import br.com.wadahouse.repository.AcademySettingsRepository.Snapshot;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AcademySettingsService {
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<org.springframework.boot.info.BuildProperties> buildProperties;
    public String applicationVersion(){authorization.require(Permission.MANAGE_ACADEMY_SETTINGS);var value=buildProperties.getIfAvailable();return value==null?"Versão não informada":value.getVersion();}
    private final SessionService session;
    private final AuthorizationService authorization;
    private final AcademySettingsRepository repository;
    private final AcademicTime time;
    private final TransactionTemplate transactions;
    private static final int MAX_IMAGE=5*1024*1024;
    private static final Set<String> STATES=Set.of("AC","AL","AP","AM","BA","CE","DF","ES","GO","MA","MT","MS","MG","PA","PB","PR","PE","PI","RJ","RN","RS","RO","RR","SC","SP","SE","TO");

    public AcademySettingsService(SessionService session,AuthorizationService authorization,
            AcademySettingsRepository repository,AcademicTime time,PlatformTransactionManager manager) {
        this.session=session;this.authorization=authorization;this.repository=repository;this.time=time;
        transactions=new TransactionTemplate(manager);
    }
    /** Login and window branding are public; all administrative reads keep their existing authorization. */
    public br.com.wadahouse.model.AcademyLogo applicationLogo(){return repository.applicationLogo();}
    public long sessionStamp(){return session.currentGeneration();}
    public boolean isCurrent(long stamp){return session.isCurrent(stamp);}
    public ZoneId zone(){return time.zone();}
    private void require(long stamp){
        if(!session.isCurrent(stamp))throw new SecurityException("Sua sessão mudou. Reabra Configurações para continuar.");
        authorization.require(Permission.MANAGE_ACADEMY_SETTINGS);
    }
    public Snapshot load(long stamp){
        synchronized(session){require(stamp);return transactions.execute(tx->repository.read());}
    }
    /** Fonte institucional reutilizável para módulos autorizados; não altera a configuração. */
    public Snapshot institutionalIdentity(){
        synchronized(session){authorization.require(Permission.VIEW_DASHBOARD);return repository.read();}
    }
    public Snapshot save(long stamp,long revision,AcademyData input,byte[] logo){
        return save(stamp,revision,input,logo,null);
    }
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.context.ApplicationEventPublisher events;
    public void testSound(long stamp,br.com.wadahouse.model.SoundPreferences draft){
        synchronized(session){require(stamp);}
        notifySound(new br.com.wadahouse.model.SoundPreferences.Preview(draft));
    }
    private void notifySound(Object event){try{if(events!=null)events.publishEvent(event);}catch(RuntimeException | LinkageError failure){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Áudio indisponível; configurações preservadas.");}}
    public Snapshot save(long stamp,long revision,AcademyData input,byte[] logo,Integer tolerance){
        return save(stamp,revision,input,logo,tolerance,null);
    }
    public Snapshot save(long stamp,long revision,AcademyData input,byte[] logo,Integer tolerance,br.com.wadahouse.model.SoundPreferences sound){
        return save(stamp,revision,input,logo,tolerance,sound,null);
    }
    public Snapshot save(long stamp,long revision,AcademyData input,byte[] logo,Integer tolerance,br.com.wadahouse.model.SoundPreferences sound,br.com.wadahouse.model.EnrollmentStrategy strategy){
        if(tolerance!=null && (tolerance<1 || tolerance>100))throw new IllegalArgumentException("Informe uma tolerância de coleta de 1 a 100%.");
        byte[] captured=logo==null?null:logo.clone();
        synchronized(session){require(stamp);}
        var errors=validate(input);
        if(!errors.isEmpty())throw new IllegalArgumentException(String.join("\n",errors.values()));
        byte[] normalized=captured==null?null:normalizeLogo(captured);
        synchronized(session){
            require(stamp);
            var saved=transactions.execute(tx->{
                if(!repository.update(revision,clean(input),normalized))
                    throw new IllegalStateException("As configurações foram alteradas em outra tela. Seu rascunho foi mantido. Cancele as alterações para recarregar os dados atuais antes de salvar novamente.");
                if(tolerance!=null)repository.updateTolerance(tolerance);
                if(sound!=null)repository.updateSound(sound);
                if(strategy!=null)repository.updateEnrollmentStrategy(strategy);
                return repository.read();
            });
            // The transaction has committed. Drafts and failed saves never become application branding.
            if(events!=null)try{events.publishEvent(new br.com.wadahouse.model.AcademyLogo(saved.logo(),saved.revision()));}
            catch(RuntimeException | LinkageError failure){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Dados salvos; atualização da marca indisponível nesta janela.");}
            notifySound(new br.com.wadahouse.model.SoundPreferences.Saved(saved.sound()));
            return saved;
        }
    }
    public byte[] prepareLogo(long stamp,Path file){
        synchronized(session){require(stamp);}
        try(var source=Files.newInputStream(file)){
            byte[] logo=normalizeLogo(source.readNBytes(MAX_IMAGE+1));
            synchronized(session){require(stamp);}
            return logo;
        }catch(IOException ex){throw new IllegalArgumentException("Não foi possível ler o logotipo. Verifique o arquivo e escolha outra imagem PNG ou JPG.",ex);}
    }
    private byte[] normalizeLogo(byte[] bytes){
        if(bytes.length==0||bytes.length>MAX_IMAGE)throw new IllegalArgumentException("Escolha um logotipo PNG ou JPG de até 5 MB.");
        try(var stream=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))){
            var readers=ImageIO.getImageReaders(stream);
            if(!readers.hasNext())throw new IllegalArgumentException("O logotipo não é uma imagem válida. Escolha um arquivo PNG ou JPG.");
            var reader=readers.next();
            try{
                String format=reader.getFormatName();
                if(!format.equalsIgnoreCase("png")&&!format.equalsIgnoreCase("jpeg"))throw new IllegalArgumentException("Formato de logotipo não aceito. Escolha PNG ou JPG.");
                reader.setInput(stream);int w=reader.getWidth(0),h=reader.getHeight(0);
                if(w<=0||h<=0||(long)w*h>12000000)throw new IllegalArgumentException("Escolha um logotipo com até 12 megapixels.");
                var original=reader.read(0);double scale=Math.min(1,512.0/Math.max(w,h));
                var image=new BufferedImage(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),BufferedImage.TYPE_INT_ARGB);
                var graphics=image.createGraphics();
                try{graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);graphics.drawImage(original,0,0,image.getWidth(),image.getHeight(),null);}
                finally{graphics.dispose();}
                var output=new ByteArrayOutputStream();ImageIO.write(image,"png",output);return output.toByteArray();
            }finally{reader.dispose();}
        }catch(IOException ex){throw new IllegalArgumentException("Não foi possível abrir o logotipo. Escolha outro arquivo PNG ou JPG válido.",ex);}
    }
    private static String t(String text){return text==null?"":text.strip();}
    private static AcademyData clean(AcademyData d){
        return new AcademyData(t(d.name()),t(d.tradeName()),t(d.legalName()),t(d.cnpj()).toUpperCase(Locale.ROOT),t(d.foundedOn()),t(d.responsible()),
            t(d.postalCode()),t(d.street()),t(d.number()),t(d.complement()),t(d.neighborhood()),t(d.city()),t(d.state()).toUpperCase(Locale.ROOT),
            t(d.phone()),t(d.whatsapp()),t(d.email()),t(d.website()),t(d.instagram()),t(d.opensAt()),t(d.closesAt()),t(d.attendanceTarget()).replace(',','.'),d.days());
    }
    public static Map<String,String> validate(AcademyData raw){
        var errors=new LinkedHashMap<String,String>();
        if(raw==null){errors.put("name","Informe os dados da academia.");return errors;}
        var d=clean(raw);
        if(d.name().isBlank())errors.put("name","O nome da academia é obrigatório e não pode ficar em branco.");
        limit(errors,"name",d.name(),150);limit(errors,"tradeName",d.tradeName(),150);limit(errors,"legalName",d.legalName(),200);
        limit(errors,"responsible",d.responsible(),150);limit(errors,"street",d.street(),200);limit(errors,"number",d.number(),20);
        limit(errors,"complement",d.complement(),150);limit(errors,"neighborhood",d.neighborhood(),100);limit(errors,"city",d.city(),100);
        if(!d.cnpj().isEmpty()&&!validCnpj(d.cnpj()))errors.put("cnpj","Complete as 14 posições do CNPJ, com dois dígitos verificadores válidos. As primeiras 12 posições aceitam letras e números. Não há consulta à Receita Federal.");
        if(!d.foundedOn().isEmpty())try{
            if(LocalDate.parse(d.foundedOn()).isAfter(LocalDate.now()))throw new DateTimeException("futura");
        }catch(DateTimeException ex){errors.put("foundedOn","Informe uma data de fundação válida, que não esteja no futuro.");}
        if(!d.postalCode().isEmpty()&&!d.postalCode().matches("\\d{5}-?\\d{3}"))errors.put("postalCode","Complete o CEP com 8 números ou deixe o campo vazio.");
        if(!d.state().isEmpty()&&!STATES.contains(d.state()))errors.put("state","Selecione uma UF válida.");
        phone(errors,"phone",d.phone());phone(errors,"whatsapp",d.whatsapp());
        if(!d.email().isEmpty()&&(d.email().length()>254||!d.email().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")))errors.put("email","Informe um e-mail válido, como contato@academia.com.br.");
        if(!d.website().isEmpty())try{
            var uri=URI.create(d.website());
            if(d.website().length()>500||uri.getHost()==null||!Set.of("http","https").contains(uri.getScheme())||uri.getUserInfo()!=null)throw new IllegalArgumentException();
        }catch(IllegalArgumentException ex){errors.put("website","Informe o site completo com http:// ou https://, como https://academia.com.br.");}
        if(!d.instagram().isEmpty()&&!d.instagram().matches("@?[A-Za-z0-9_.]{1,30}"))errors.put("instagram","Informe o nome do perfil do Instagram, com ou sem @, até 30 letras, números, pontos ou sublinhados.");
        for(var entry:Map.of("opensAt",d.opensAt(),"closesAt",d.closesAt()).entrySet()){
            if(!entry.getValue().isEmpty())try{LocalTime.parse(entry.getValue(),DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT));}
            catch(DateTimeException ex){errors.put(entry.getKey(),"Complete o horário no formato HH:mm, entre 00:00 e 23:59.");}
        }
        if(d.opensAt().isEmpty()!=d.closesAt().isEmpty())errors.put(d.opensAt().isEmpty()?"opensAt":"closesAt","Informe abertura e encerramento, ou deixe os dois horários vazios.");
        if(!d.attendanceTarget().isEmpty())try{
            var target=new java.math.BigDecimal(d.attendanceTarget());
            if(target.signum()<0||target.compareTo(new java.math.BigDecimal("100"))>0||target.scale()>2)throw new IllegalArgumentException();
        }catch(IllegalArgumentException ex){errors.put("attendanceTarget","Informe uma meta de 0 a 100%, com até duas casas decimais, ou deixe vazio.");}
        return Collections.unmodifiableMap(errors);
    }
    private static void limit(Map<String,String> errors,String key,String value,int limit){if(value.length()>limit)errors.put(key,"Use até "+limit+" caracteres neste campo.");}
    private static void phone(Map<String,String> errors,String key,String value){
        int digits=value.replaceAll("\\D","").length();
        if(!value.isEmpty()&&(value.length()>30||digits<7||digits>15||!value.matches("[+()0-9 .-]+")))errors.put(key,"Complete o telefone com DDD. Outros formatos aceitam de 7 a 15 números, incluindo o código do país.");
    }
    private static boolean validCnpj(String text){
        if(!text.matches("([A-Z0-9]{12}\\d{2}|[A-Z0-9]{2}\\.[A-Z0-9]{3}\\.[A-Z0-9]{3}/[A-Z0-9]{4}-\\d{2})"))return false;
        String digits=text.replaceAll("[./-]","");if(digits.chars().distinct().count()==1)return false;
        // Receita/Serpro: módulo 11, valor ASCII menos 48, inclusive para letras.
        for(int size=12;size<=13;size++){
            int sum=0,weight=size-7;
            for(int i=0;i<size;i++){sum+=(digits.charAt(i)-'0')*weight;if(--weight==1)weight=9;}
            int remainder=sum%11,check=remainder<2?0:11-remainder;
            if(digits.charAt(size)-'0'!=check)return false;
        }
        return true;
    }
}
