package br.com.wadahouse.config;

import java.lang.reflect.*;
import java.sql.*;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.AbstractDataSource;

/** Holds the shared snapshot lease until each connection is closed, including Spring transactions. */
public final class SnapshotDataSource extends AbstractDataSource {
    private final DataSource delegate;
    public SnapshotDataSource(DataSource delegate){this.delegate=delegate;}
    public Connection getConnection()throws SQLException{return open(null,null);}
    public Connection getConnection(String user,String password)throws SQLException{return open(user,password);}
    private Connection open(String user,String password)throws SQLException {
        var lease=StorageGate.read();Connection connection;
        try{connection=user==null?delegate.getConnection():delegate.getConnection(user,password);}
        catch(SQLException|RuntimeException failure){lease.close();throw failure;}
        return (Connection)Proxy.newProxyInstance(Connection.class.getClassLoader(),new Class<?>[]{Connection.class},new InvocationHandler(){
            boolean closed;
            public Object invoke(Object proxy,Method method,Object[] args)throws Throwable {
                if(method.getDeclaringClass()==Object.class)return switch(method.getName()){
                    case "equals" -> proxy==args[0];case "hashCode" -> System.identityHashCode(proxy);default -> "SnapshotConnection[closed="+closed+"]";
                };
                if(method.getName().equals("close")){
                    if(!closed){closed=true;try{connection.close();}finally{lease.close();}}return null;
                }
                try{return method.invoke(connection,args);}catch(InvocationTargetException failure){throw failure.getCause();}
            }
        });
    }
}
