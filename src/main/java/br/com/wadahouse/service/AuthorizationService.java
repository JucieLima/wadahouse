package br.com.wadahouse.service;



import br.com.wadahouse.model.Permission;

import br.com.wadahouse.model.Role;

import java.util.EnumSet;

import org.springframework.stereotype.Service;



@Service

public class AuthorizationService {

    private final SessionService session;



    public AuthorizationService(SessionService session) { this.session = session; }



    public boolean can(Permission permission) {

        try {

            var user = session.requireUser();

            return permission != null && !user.passwordChangeRequired() && allowed(user.role()).contains(permission);

        } catch (IllegalStateException exception) {

            return false;

        }

    }



    public void require(Permission permission) {

        session.requireUser();

        if (!can(permission)) throw new SecurityException("Seu usuário não tem permissão para esta operação.");

    }



    public br.com.wadahouse.model.User currentUser() { return session.requireUser(); }

    /** Uma leitura do titular para consumidores que precisam de várias permissões no mesmo snapshot. */
    public java.util.Set<Permission> permissions() {
        var user=session.requireUser();
        return user.passwordChangeRequired()?java.util.Set.of():java.util.Set.copyOf(allowed(user.role()));
    }



    /** Contas de desenvolvedor são exclusivas do provisionamento inicial. */

    public void requireManageRole(Role role) {

        require(Permission.MANAGE_USERS);

        if (role == null || role == Role.DEVELOPER) throw new SecurityException("Contas de desenvolvedor não podem ser gerenciadas nesta tela.");

    }



    private EnumSet<Permission> allowed(Role role) {

        return switch (role) {

            case DEVELOPER, ADMIN -> EnumSet.allOf(Permission.class);

            case TEACHER -> EnumSet.of(Permission.VIEW_DASHBOARD, Permission.READ_STUDENTS,

                    Permission.VIEW_CLASSES, Permission.MANAGE_CLASS_SCHEDULES, Permission.VIEW_SESSIONS, Permission.RUN_SESSIONS,
                    Permission.RECORD_ATTENDANCE, Permission.VIEW_ATTENDANCE_HISTORY);

            case STUDENT -> EnumSet.of(Permission.VIEW_DASHBOARD, Permission.READ_STUDENTS);

        };

    }

}

