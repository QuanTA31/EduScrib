package org.example.be;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class BeApplicationTests {

    /** The Spring context starts with the test profile. */
    @Test
    void contextLoads() {
    }

    /** The POI version on the classpath is at least 5.4.0 (SEC-15: older versions have known vulnerabilities). */
    @Test
    void poiVersionIsPatched() {
        String[] parts = org.apache.poi.Version.getVersion().split("\\.");
        int major = Integer.parseInt(parts[0]);
        int minor = Integer.parseInt(parts[1]);
        org.assertj.core.api.Assertions.assertThat(major * 1000 + minor).isGreaterThanOrEqualTo(5 * 1000 + 4);
    }

}
