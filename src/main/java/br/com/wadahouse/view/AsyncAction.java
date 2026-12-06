package br.com.wadahouse.view;

import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.concurrent.Task;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import org.slf4j.LoggerFactory;

/** Mantém BCrypt e acesso ao disco fora da thread gráfica. */
public final class AsyncAction {
    private AsyncAction() { }

    public static <T> Task<T> run(javafx.scene.Node button, Label message, Callable<T> work, Consumer<T> success) {
        return run(button,message,work,success,failure -> {if(!(failure instanceof IllegalArgumentException)){UserFeedback.error(button,UserFeedback.description(failure));message.setText("");}});
    }
    public static <T> Task<T> run(javafx.scene.Node button, Label message, Callable<T> work, Consumer<T> success,Consumer<Throwable> failed) {
        return execute(button,message,work,success,failed,true);
    }
    /** Read-only selection queries must never disable their table and steal keyboard focus. */
    public static <T> Task<T> query(javafx.scene.Node owner,Label message,Callable<T> work,Consumer<T> success,Consumer<Throwable> failed){
        return execute(owner,message,work,success,failed,false);
    }
    public static boolean querying(javafx.scene.Node owner){return ((Number)owner.getProperties().getOrDefault(AsyncAction.class,0)).intValue()>0;}
    private static void queryCount(javafx.scene.Node owner,int change){owner.getProperties().put(AsyncAction.class,((Number)owner.getProperties().getOrDefault(AsyncAction.class,0)).intValue()+change);}
    private static <T> Task<T> execute(javafx.scene.Node button,Label message,Callable<T> work,Consumer<T> success,Consumer<Throwable> failed,boolean blocking){
        if(blocking)button.setDisable(true);else queryCount(button,1);
        message.setText("Aguarde…");
        Task<T> task = new Task<>() {
            @Override protected T call() throws Exception { return work.call(); }
        };
        task.setOnSucceeded(event -> {
            if(blocking)button.setDisable(false);else queryCount(button,-1);
            message.setText("");
            success.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            if(blocking)button.setDisable(false);else queryCount(button,-1);
            if (task.getException() instanceof IllegalArgumentException || task.getException() instanceof SecurityException
                    || task.getException() instanceof IllegalStateException) {
                message.setText(task.getException().getMessage());
            } else {
                message.setText("Não foi possível concluir. Tente novamente.");
                LoggerFactory.getLogger(AsyncAction.class).error("Falha na operação de conta", task.getException());
            }
            failed.accept(task.getException());
        });
        Thread thread = new Thread(task, "account-operation");
        thread.setDaemon(true);
        thread.start();
        return task;
    }
}
