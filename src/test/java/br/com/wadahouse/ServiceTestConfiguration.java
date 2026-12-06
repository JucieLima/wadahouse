package br.com.wadahouse;

import br.com.wadahouse.config.SpringConfiguration;
import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.dao.annotation.PersistenceExceptionTranslationPostProcessor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/** Real domain beans, migrations, transactions and SQLite; no Boot auto-configuration per method.
 * Every opening still owns a fresh graph/database: tests replace clocks, readers and repository spies. */
@TestConfiguration(proxyBeanMethods=false)
@Profile("service-test-fixture")
@EnableTransactionManagement(proxyTargetClass=true)
@ComponentScan(basePackages="br.com.wadahouse",excludeFilters={
    @ComponentScan.Filter(type=FilterType.ASSIGNABLE_TYPE,classes=SpringConfiguration.class),
    @ComponentScan.Filter(type=FilterType.ANNOTATION,classes=TestConfiguration.class)
})
class ServiceTestConfiguration {
    @Bean JdbcTemplate jdbcTemplate(DataSource source){return new JdbcTemplate(source);}
    @Bean PlatformTransactionManager transactionManager(DataSource source){return new DataSourceTransactionManager(source);}
    @Bean @Lazy @org.springframework.boot.autoconfigure.condition.ConditionalOnResource(resources="classpath:META-INF/build-info.properties")
    org.springframework.boot.info.BuildProperties buildProperties() throws java.io.IOException {
        var raw=new java.util.Properties();try(var input=getClass().getResourceAsStream("/META-INF/build-info.properties")){raw.load(input);}
        var values=new java.util.Properties();raw.forEach((key,value)->values.setProperty(key.toString().replaceFirst("^build\\.",""),value.toString()));
        return new org.springframework.boot.info.BuildProperties(values);
    }
    @Bean static PersistenceExceptionTranslationPostProcessor repositoryExceptions(){return new PersistenceExceptionTranslationPostProcessor();}
    @Bean static BeanFactoryPostProcessor unusedServicesStayLazy(){return factory->{
        for(String name:factory.getBeanDefinitionNames()){
            var definition=factory.getBeanDefinition(name);String type=definition.getBeanClassName();
            if(type!=null&&(type.startsWith("br.com.wadahouse.service.")||type.startsWith("br.com.wadahouse.view.")||type.startsWith("br.com.wadahouse.controller.")||type.startsWith("br.com.wadahouse.repository.")))definition.setLazyInit(true);
        }
    };}
}
