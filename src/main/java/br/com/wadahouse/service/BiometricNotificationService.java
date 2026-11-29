package br.com.wadahouse.service;

import br.com.wadahouse.model.Permission;
import br.com.wadahouse.repository.BiometricNotificationRepository;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class BiometricNotificationService {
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
