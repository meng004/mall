package com.macro.mall.sdc.e6;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Track A (履约订单): 验证外置 RabbitMQ 5673 与 auto-startup:false（F3 排障依据，零改业务源码）。 */
class SDCE601MqConfigTest {
    private static Path mallRoot() {
        for (Path cur = Path.of("").toAbsolutePath().normalize(); cur != null; cur = cur.getParent()) {
            if (Files.isRegularFile(cur.resolve("pom.xml")) && Files.isDirectory(cur.resolve("SDC/environment"))) return cur;
        }
        throw new IllegalStateException("Missing mall root");
    }

    @Test
    @SuppressWarnings("unchecked")
    void sdcConfigTargetsPort5673AndDisablesRabbitListeners() throws Exception {
        try (InputStream in = Files.newInputStream(mallRoot().resolve("SDC/environment/application-sdc.yml"))) {
            Map<String, Object> root = new Yaml().load(in);
            Map<String, Object> mq = (Map<String, Object>) ((Map<String, Object>) root.get("spring")).get("rabbitmq");
            assertEquals(5673, mq.get("port"));
            assertEquals("/mall", mq.get("virtual-host"));
            Map<String, Object> listener = (Map<String, Object>) mq.get("listener");
            assertEquals(false, ((Map<String, Object>) listener.get("simple")).get("auto-startup"));
            assertEquals(false, ((Map<String, Object>) listener.get("direct")).get("auto-startup"));
        }
    }

    @Test
    void orderCancelReceiverStillExistsWithoutCodeChanges() throws Exception {
        String receiver = Files.readString(mallRoot().resolve("mall-portal/src/main/java/com/macro/mall/portal/component/CancelOrderReceiver.java"));
        assertTrue(receiver.contains("@RabbitListener(queues = \"mall.order.cancel\")"));
    }
}
