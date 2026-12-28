package org.example.file_sync_service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@org.springframework.context.annotation.Import(io.github.anhvohoanghuy.identityauth.SharedIdentityAuthConfiguration.class)
@org.springframework.boot.persistence.autoconfigure.EntityScan(basePackages={"org.example.file_sync_service","io.github.anhvohoanghuy.identityauth.identity_context.infrastructure.entity","io.github.anhvohoanghuy.identityauth.auth.infrastructure.entity"})
@org.springframework.data.jpa.repository.config.EnableJpaRepositories(basePackages={"org.example.file_sync_service","io.github.anhvohoanghuy.identityauth.identity_context.infrastructure.repository","io.github.anhvohoanghuy.identityauth.auth.infrastructure.repository"})
@SpringBootApplication
public class FileSyncServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(FileSyncServiceApplication.class, args);
    }

}
