package com.powervoice.vois;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class VoisApplication {
    public static void main(String[] args) { SpringApplication.run(VoisApplication.class, args); }
}
