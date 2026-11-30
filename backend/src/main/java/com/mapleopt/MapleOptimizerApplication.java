package com.mapleopt;

import com.mapleopt.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties({AppProperties.class, com.mapleopt.config.MailProperties.class})
public class MapleOptimizerApplication {
    public static void main(String[] args) {
        SpringApplication.run(MapleOptimizerApplication.class, args);
    }
}
