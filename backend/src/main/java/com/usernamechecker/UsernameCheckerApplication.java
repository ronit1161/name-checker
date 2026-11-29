package com.usernamechecker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class UsernameCheckerApplication {
    public static void main(String[] args) {
        SpringApplication.run(UsernameCheckerApplication.class, args);
    }
}
