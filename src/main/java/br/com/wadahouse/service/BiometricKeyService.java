package br.com.wadahouse.service;

import br.com.wadahouse.model.Permission;
import br.com.wadahouse.repository.BiometricTemplateRepository;
import br.com.wadahouse.service.biometric.*;
import java.nio.file.*;
import org.springframework.stereotype.Service;

/** Local cryptographic maintenance only. Never calls the reader or changes biometric templates. */
@Service
public final class BiometricKeyService {
    public record Status(BiometricKeyFiles.State state,String path,String message,boolean canInitialize,int verifiedTemplates) { }
    private final TemplateCipher cipher;
    private final BiometricTemplateRepository templates;
    private final AuthorizationService authorization;
    private final SessionService session;
    public BiometricKeyService(TemplateCipher cipher,BiometricTemplateRepository templates,AuthorizationService authorization,SessionService session) {
        this.cipher=cipher;this.templates=templates;this.authorization=authorization;this.session=session;
    }
    private void require(long stamp) {
        if(!session.isCurrent(stamp))throw new SecurityException("Sua sessão mudou. Reabra Configurações para continuar.");
        authorization.require(Permission.MANAGE_ACADEMY_SETTINGS);authorization.require(Permission.MANAGE_BIOMETRICS);
    }
    public synchronized Status status(long stamp) {
        require(stamp);var files=cipher.files();Path path;
        try { path=files.activePath(); }
        catch(BiometricKeyFiles.KeyFailure e){
            if(files.fileEvidence())synchronized(session){require(stamp);templates.noteEvidence();}
            return new Status(e.state(),"Localização indisponível",e.getMessage(),false,0);
        }
        if(Files.exists(path,LinkOption.NOFOLLOW_LINKS)||files.fileEvidence())synchronized(session){require(stamp);templates.noteEvidence();}
        try {
            int count=templates.validateCandidate(path);
            synchronized(session){require(stamp);templates.rememberKey(path);}
            return new Status(BiometricKeyFiles.State.AVAILABLE,path.toString(),count==0
                    ?"Chave disponível e protegida. Não há templates armazenados para conferir. Mantenha um backup seguro da chave."
                    :"Chave disponível e compatível com os "+count+" template(s) armazenado(s).",false,count);
        }catch(BiometricKeyFiles.KeyFailure e) {
            require(stamp);
            boolean canInitialize=e.state()==BiometricKeyFiles.State.MISSING&&!templates.hasEvidence()&&!files.fileEvidence();
            return new Status(e.state(),path.toString(),e.getMessage()+(canInitialize?" Esta instalação pode inicializar sua primeira chave.":" A inicialização de outra chave está bloqueada; localize a original."),canInitialize,0);
        }catch(IllegalStateException e) {
            require(stamp);
            return new Status(BiometricKeyFiles.State.INVALID,path.toString(),"A compatibilidade da chave com o banco não foi confirmada. Preserve os arquivos e localize a chave original; não gere outra.",false,0);
        }
    }
    public synchronized Status initialize(long stamp) {
        require(stamp);var files=cipher.files();
        synchronized(session) {
            require(stamp);
            if(!status(stamp).canInitialize()||!templates.reserveInitialization())throw new IllegalStateException("A inicialização está bloqueada: há uma chave, dados protegidos ou evidências anteriores. Localize a chave original.");
            files.createNew();templates.rememberKey(files.activePath());
        }
        return status(stamp);
    }
    public synchronized Status locate(long stamp,Path candidate) {
        require(stamp);
        if(candidate==null)throw new IllegalArgumentException("Selecione o arquivo da chave existente.");
        Path path=candidate.toAbsolutePath().normalize();
        int count=templates.validateCandidate(path);
        synchronized(session) {
            require(stamp);
            // The override remains authoritative; do not save a selection that would not actually be used.
            if(cipher.files().externallyConfigured()&&!cipher.files().activePath().equals(path))
                throw new IllegalStateException("A configuração externa define outro caminho e tem prioridade. Selecione esse arquivo ou solicite ao responsável o ajuste da configuração.");
            templates.rememberKey(path);cipher.files().select(path);
        }
        Status current=status(stamp);
        return new Status(current.state(),current.path(),count==0
                ?"Chave existente selecionada e protegida. Não há templates armazenados para comprovar compatibilidade com dados antigos. Guarde o arquivo original."
                :"Chave existente selecionada e compatível com todos os "+count+" template(s). O arquivo original foi preservado.",false,count);
    }
}
