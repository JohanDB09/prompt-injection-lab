package edu.lab;

import edu.lab.configuration.OllamaProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties({OllamaProperties.class, edu.lab.configuration.DirectLabProperties.class,
    edu.lab.configuration.IndirectProperties.class})
public class LabApplication {
    public static void main(String[] args) { SpringApplication.run(LabApplication.class, args); }
}
