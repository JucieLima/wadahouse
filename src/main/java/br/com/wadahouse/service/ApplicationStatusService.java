package br.com.wadahouse.service;

import br.com.wadahouse.model.Permission;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Passive telemetry: never opens, polls or reserves the biometric device. */
@Service
public final class ApplicationStatusService {
    public record Status(String database, String reader, String monitor, String version) { }
    private final JdbcTemplate jdbc;
    private final BiometricAttendanceMonitor monitor;
    private final AuthorizationService authorization;
    private final ObjectProvider<BuildProperties> build;
    public ApplicationStatusService(JdbcTemplate jdbc, BiometricAttendanceMonitor monitor,
            AuthorizationService authorization, ObjectProvider<BuildProperties> build) {
        this.jdbc=jdbc; this.monitor=monitor; this.authorization=authorization; this.build=build;
    }
    public String version(){var properties=build.getIfAvailable();return properties==null?"Versão não informada":properties.getVersion();}
    public Status load() {
        String database;
        try { database = Integer.valueOf(1).equals(jdbc.queryForObject("SELECT 1", Integer.class))
                ? "Sistema disponível" : "Sistema: resposta indisponível"; }
        catch (org.springframework.dao.DataAccessException failure) { database="Sistema indisponível — tente novamente"; }
        String reader="Leitor: acesso restrito", state="Monitor: acesso restrito";
        if (authorization.can(Permission.MANAGE_BIOMETRICS) && authorization.can(Permission.RECORD_ATTENDANCE)) {
            var snapshot=monitor.snapshot();
            reader=!monitor.enabled()?"Leitor: desabilitado":switch(snapshot.state()) {
                case WAITING -> "Leitor: aguardando digital";
                case DISCONNECTED -> "Leitor: desconectado";
                case ERROR -> "Leitor: falha — confira o monitor";
                case EXCLUSIVE_OPERATION -> "Leitor: em operação exclusiva";
                default -> "Leitor: sem captura ativa";
            };
            state="Monitor: "+switch(snapshot.state()) {
                case STOPPED -> "parado"; case STARTING -> "iniciando"; case WAITING -> "identificação ativa";
                case PAUSING -> "pausando"; case PAUSED -> "pausado"; case STOPPING -> "parando";
                case DISCONNECTED -> "desconectado"; case REVOKED -> "sessão invalidada"; case ERROR -> "falha";
                case PREPARING_EXCLUSIVE -> "preparando operação"; case EXCLUSIVE_OPERATION -> "operação exclusiva";
                case RESUMING -> "retomando";
            };
        }
        var properties=build.getIfAvailable();
        return new Status(database,reader,state,"WadaHouse");
    }
}
