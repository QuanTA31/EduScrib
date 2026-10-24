package org.example.be;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

// The in-memory "generated security password" user is never used (JWT auth only), so its auto-configuration is excluded
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
@EnableScheduling
public class BeApplication {

    /** Starts the EduScrib backend. */
    public static void main(String[] args) {
        SpringApplication.run(BeApplication.class, args);
    }

}
