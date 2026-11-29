package com.macro.mall.sdc.e6;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Track C (营销治理): 验证 Redis 16379 隔离配置与根 pom docker-maven-plugin package 绑定（F1/跳过构建依据）。 */
class SDCE603RedisArtifactTest {
    private static Path mallRoot() {
        for (Path cur = Path.of("").toAbsolutePath().normalize(); cur != null; cur = cur.getParent()) {
            if (Files.isRegularFile(cur.resolve("pom.xml")) && Files.isDirectory(cur.resolve("SDC/environment"))) return cur;
        }
        throw new IllegalStateException("Missing mall root");
    }

    @Test
    @SuppressWarnings("unchecked")
    void sdcProfileIsolatesRedisOnPort16379WithZeroProductionSecrets() throws Exception {
        String ymlRaw = Files.readString(mallRoot().resolve("SDC/environment/application-sdc.yml"));
        assertFalse(ymlRaw.contains("sk-"), "Course profile must not contain API secrets");
        assertFalse(ymlRaw.contains("Bearer "), "Course profile must not contain bearer tokens");
        try (InputStream in = Files.newInputStream(mallRoot().resolve("SDC/environment/application-sdc.yml"))) {
            Map<String, Object> root = new Yaml().load(in);
            Map<String, Object> data = (Map<String, Object>) ((Map<String, Object>) root.get("spring")).get("data");
            assertEquals(16379, ((Map<String, Object>) data.get("redis")).get("port"));
        }
        String rootPom = Files.readString(mallRoot().resolve("pom.xml"));
        assertTrue(rootPom.contains("docker-maven-plugin"), "Root pom binds docker build during package unless -Ddocker.skip=true");
    }

    @Test
    void memberCouponReadEndpointExistsWithoutModifyingBusinessSource() throws Exception {
        String ctrl = Files.readString(mallRoot().resolve("mall-portal/src/main/java/com/macro/mall/portal/controller/UmsMemberCouponController.java"));
        assertTrue(ctrl.contains("/member/coupon"));
    }
}
