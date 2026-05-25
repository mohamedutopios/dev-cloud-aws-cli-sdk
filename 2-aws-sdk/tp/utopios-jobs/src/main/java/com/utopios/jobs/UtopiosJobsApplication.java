package com.utopios.jobs;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class UtopiosJobsApplication {

    public static void main(String[] args) {
        SpringApplication.run(UtopiosJobsApplication.class, args);
    }
}
