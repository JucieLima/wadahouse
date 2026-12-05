package br.com.wadahouse.service;

import br.com.wadahouse.model.Permission;
import br.com.wadahouse.repository.BiometricNotificationRepository;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class BiometricNotificationService {
    public enum Category {
        ALL("Todas"), COMPLETED("Operações concluídas"), FAILED("Falhas"), PENDING("Pendências"), CANCELED("Cancelamentos");
        private final String label;Category(String label){this.label=label;}@Override public String toString(){return label;}
    }
    /** Presentation classification only. Historical types/details remain unchanged in storage. */
    public static Category category(BiometricNotificationRepository.Notification n){
        String type=n.type(),details=n.details();
        if(type.contains("pendente"))return Category.PENDING;
        if(type.equals("Cancelamento") || details.contains("ERROR_CAPTURE_CANCELED") || details.contains("CANCEL_REQUESTED")
                || details.startsWith("Captura cancelada") || details.startsWith("A captura foi cancelada")
                || details.startsWith("Solicitação cancelada"))return Category.CANCELED;
        if(type.startsWith("Falha"))return Category.FAILED;
        if(type.equals("Operação concluída"))return Category.COMPLETED;
        return Category.ALL;
    }
    private final BiometricNotificationRepository notifications;
    private final AuthorizationService auth;
    public BiometricNotificationService(BiometricNotificationRepository notifications,AuthorizationService auth){this.notifications=notifications;this.auth=auth;}
    public List<BiometricNotificationRepository.Notification> list(){
        auth.require(Permission.MANAGE_BIOMETRICS);
        notifications.importPending();
        return notifications.list();
    }
    public void add(String type,String text){auth.require(Permission.MANAGE_BIOMETRICS);notifications.add(type,text.lines().findFirst().orElse(type),text,null);}
    public void dismiss(long id){auth.require(Permission.MANAGE_BIOMETRICS);notifications.dismiss(id);}
    public void clear(long throughId){auth.require(Permission.MANAGE_BIOMETRICS);notifications.clear(throughId);}
}
