package com.fitcore;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class FitCoreApplication {
    public static void main(String[] args) {
        System.setProperty("server.port", "8081");
        System.setProperty("spring.datasource.url", "jdbc:sqlite:fitcore.db");
        System.setProperty("spring.datasource.driver-class-name", "org.sqlite.JDBC");
        System.setProperty("spring.jpa.database-platform", "org.hibernate.community.dialect.SQLiteDialect");
        System.setProperty("spring.jpa.hibernate.ddl-auto", "update");
        System.setProperty("spring.jpa.show-sql", "true");

        SpringApplication.run(FitCoreApplication.class, args);
    }
}