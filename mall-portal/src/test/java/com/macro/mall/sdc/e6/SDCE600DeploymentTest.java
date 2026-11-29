package com.macro.mall.sdc.e6;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SDCE600DeploymentTest {
    private static Path mallRoot() {
        Path p = Path.of("").toAbsolutePath().normalize();
        for (Path cur = p; cur != null; cur = cur.getParent()) {
            if (Files.isRegularFile(cur.resolve("pom.xml")) && Files.isDirectory(cur.resolve("SDC/environment"))) {
                return cur;
            }
        }
        throw new IllegalStateException("Cannot find mall root from " + p);
    }

    @Test
    void portalPomConfiguresExecClassifierKeepingLibraryJarSeparate() throws Exception {
        String pom = Files.readString(mallRoot().resolve("mall-portal/pom.xml"));
        assertTrue(pom.contains("spring-boot-maven-plugin"), "Expected spring-boot-maven-plugin");
        assertTrue(pom.contains("<classifier>exec</classifier>"),
                "mall-portal/pom.xml must configure <classifier>exec</classifier> for executable -exec.jar");
    }

    @Test
    @SuppressWarnings("unchecked")
    void externalSdcProfilePinsIsolatedPortsAndDisablesAutoStartup() throws Exception {
        Path yml = mallRoot().resolve("SDC/environment/application-sdc.yml");
        Map<String, Object> root;
        try (InputStream in = Files.newInputStream(yml)) {
            root = new Yaml().load(in);
        }
        Map<String, Object> spring = (Map<String, Object>) root.get("spring");
        Map<String, Object> ds = (Map<String, Object>) spring.get("datasource");
        assertTrue(String.valueOf(ds.get("url")).contains("localhost:13306/mall"));
        Map<String, Object> data = (Map<String, Object>) spring.get("data");
        assertEquals(16379, ((Map<String, Object>) data.get("redis")).get("port"));
        assertEquals(27018, ((Map<String, Object>) data.get("mongodb")).get("port"));
        Map<String, Object> mq = (Map<String, Object>) spring.get("rabbitmq");
        assertEquals(5673, mq.get("port"));
        Map<String, Object> listener = (Map<String, Object>) mq.get("listener");
        assertEquals(false, ((Map<String, Object>) listener.get("simple")).get("auto-startup"));
        assertEquals(false, ((Map<String, Object>) listener.get("direct")).get("auto-startup"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void composeFileExposesAllFourClassroomMiddlewarePortsOnLoopback() throws Exception {
        Path compose = mallRoot().resolve("SDC/environment/compose.yml");
        Map<String, Object> root;
        try (InputStream in = Files.newInputStream(compose)) {
            root = new Yaml().load(in);
        }
        Map<String, Object> services = (Map<String, Object>) root.get("services");
        assertTrue(services.keySet().containsAll(java.util.Set.of("mysql", "redis", "mongo", "rabbitmq")));
        String raw = Files.readString(compose);
        for (String port : java.util.List.of("127.0.0.1:13306:3306", "127.0.0.1:16379:6379", "127.0.0.1:27018:27017", "127.0.0.1:5673:5672")) {
            assertTrue(raw.contains(port), "Missing port mapping " + port);
        }
    }

    @Test
    void portalDefaultConfigHasNoRealProductionCredentialsOrUpstreamDockerConflict() throws Exception {
        String mainYml = Files.readString(mallRoot().resolve("mall-portal/src/main/resources/application.yml"));
        String devYml = Files.readString(mallRoot().resolve("mall-portal/src/main/resources/application-dev.yml"));
        String sdcYml = Files.readString(mallRoot().resolve("SDC/environment/application-sdc.yml"));
        assertTrue(devYml.contains("port: 8085"), "Default dev port stays 8085; 18085 is supplied via --server.port=18085");
        assertFalse(sdcYml.contains("18085"), "application-sdc.yml must not hardcode server.port 18085");
        assertFalse(mainYml.contains("sk-"), "No API keys allowed in application.yml");
    }
}
