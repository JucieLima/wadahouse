package br.com.wadahouse.config;

/** Operator messages retain the distinction between contention, access and database failures. */
public final class StartupFailure {
    private StartupFailure(){}
    public static String message(Throwable failure){
        for(Throwable cause=failure;cause!=null;cause=cause.getCause()){
            if(cause instanceof InstallationLock.Failure)return cause.getMessage();
            if(cause instanceof java.nio.file.AccessDeniedException || cause instanceof SecurityException)
                return "Sem permissão para acessar os dados. Solicite acesso de modificação ao diretório configurado; preserve o banco e a chave biométrica.";
            if(cause instanceof java.sql.SQLException)
                return "Não foi possível inicializar o banco de dados. Preserve o banco original e a chave biométrica e solicite suporte; não remova arquivos.";
        }
        return "Não foi possível abrir o ambiente de dados. Confira o diretório e suas permissões; preserve o banco e a chave biométrica e solicite suporte antes de remover arquivos.";
    }
}
