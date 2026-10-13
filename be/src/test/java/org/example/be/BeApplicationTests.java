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

}
