package com.macro.mall.sdc.e6;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Track B (商品导购): 验证外置数据源 13306 与上游 dev 3306 隔离（F2 排障依据，零改业务源码）。 */
class SDCE602DatasourceProfileTest {
    private static Path mallRoot() {
        for (Path cur = Path.of("").toAbsolutePath().normalize(); cur != null; cur = cur.getParent()) {
            if (Files.isRegularFile(cur.resolve("pom.xml")) && Files.isDirectory(cur.resolve("SDC/environment"))) return cur;
        }
        throw new IllegalStateException("Missing mall root");
    }

    @Test
    @SuppressWarnings("unchecked")
    void sdcProfileOverridesUpstream3306DatasourceToIsolated13306() throws Exception {
        try (InputStream in = Files.newInputStream(mallRoot().resolve("SDC/environment/application-sdc.yml"))) {
            Map<String, Object> root = new Yaml().load(in);
            Map<String, Object> ds = (Map<String, Object>) ((Map<String, Object>) root.get("spring")).get("datasource");
            assertTrue(String.valueOf(ds.get("url")).contains("localhost:13306/mall"));
        }
        String devYml = Files.readString(mallRoot().resolve("mall-portal/src/main/resources/application-dev.yml"));
        assertTrue(devYml.contains("3306/mall"));
    }

    @Test
    void readonlyProductSearchEndpointRemainsExposedAtExpectedPath() throws Exception {
        String ctrl = Files.readString(mallRoot().resolve("mall-portal/src/main/java/com/macro/mall/portal/controller/PmsPortalProductController.java"));
        assertTrue(ctrl.contains("\"/product\"") && ctrl.contains("\"/search\""));
    }
}
