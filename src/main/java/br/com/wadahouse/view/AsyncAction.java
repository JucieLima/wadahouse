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
        return run(button,message,work,success,failure -> UserFeedback.error(button,UserFeedback.description(failure)));
    }
    public static <T> Task<T> run(javafx.scene.Node button, Label message, Callable<T> work, Consumer<T> success,Consumer<Throwable> failed) {
        button.setDisable(true);
        message.setText("Aguarde…");
        Task<T> task = new Task<>() {
            @Override protected T call() throws Exception { return work.call(); }
        };
        task.setOnSucceeded(event -> {
            button.setDisable(false);
            message.setText("");
            success.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            button.setDisable(false);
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
