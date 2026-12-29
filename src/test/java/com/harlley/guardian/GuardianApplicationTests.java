package com.harlley.guardian;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
		"guardian.mqtt.enabled=false",
		"guardian.mqtt.control-enabled=false",
		"guardian.mqtt.silent-mode-enabled=false",
		"guardian.intelbras.host=127.0.0.1",
		"guardian.intelbras.receiver-enabled=false",
		"guardian.intelbras.diagnostic-enabled=false",
		"guardian.intelbras.complete-status-diagnostic-enabled=false"
})
class GuardianApplicationTests {

	@Test
	void contextLoads() {
	}
}