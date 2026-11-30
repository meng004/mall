package com.macro.mall.sdc.e1;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * E1-00 课堂示例：验证 mall 7 产品模块直接依赖方向、mall-mbg 生成边界、
 * 订单取消同步/异步链路锚点，以及字面静态规则扫描及其盲区（零修改产品代码）。
 */
class SDCE100ArchTest {
    private static final List<String> PRODUCT_MODULES = List.of(
            "mall-common", "mall-mbg", "mall-security", "mall-demo", "mall-admin", "mall-search", "mall-portal");
    private static final String PORTAL_CONTROLLER =
            "mall-portal/src/main/java/com/macro/mall/portal/controller/OmsPortalOrderController.java";
    private static final String ADMIN_CONTROLLER =
            "mall-admin/src/main/java/com/macro/mall/controller/UmsAdminController.java";
    private static final String ORDER_SERVICE =
            "mall-portal/src/main/java/com/macro/mall/portal/service/impl/OmsPortalOrderServiceImpl.java";

    private static Path mallRoot() {
        Path p = Path.of("").toAbsolutePath().normalize();
        for (Path cur = p; cur != null; cur = cur.getParent()) {
            if (Files.isRegularFile(cur.resolve("pom.xml")) && Files.isDirectory(cur.resolve("mall-portal"))) {
                return cur;
            }
        }
        throw new IllegalStateException("Cannot find mall root from " + p);
    }

    private static Set<String> directInternalDeps(Path root, String module) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        Document doc;
        try (var in = Files.newInputStream(root.resolve(module).resolve("pom.xml"))) {
            doc = factory.newDocumentBuilder().parse(in);
        }
        NodeList nodes = (NodeList) XPathFactory.newInstance().newXPath().evaluate(
                "/*[local-name()='project']/*[local-name()='dependencies']/*[local-name()='dependency']/*[local-name()='artifactId']/text()",
                doc, XPathConstants.NODESET);
        Set<String> deps = new LinkedHashSet<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            String aid = nodes.item(i).getNodeValue().trim();
            if (PRODUCT_MODULES.contains(aid)) {
                deps.add(aid);
            }
        }
        return deps;
    }

    @Test
    void rootPomAggregatesSevenProductModulesWithoutAdminPortalCycle() throws Exception {
        Path root = mallRoot();
        String rootPom = Files.readString(root.resolve("pom.xml"));
        for (String m : PRODUCT_MODULES) {
            assertTrue(rootPom.contains("<module>" + m + "</module>"), "Missing module " + m);
        }
        assertFalse(directInternalDeps(root, "mall-admin").contains("mall-portal"));
        assertFalse(directInternalDeps(root, "mall-portal").contains("mall-admin"));
        assertTrue(directInternalDeps(root, "mall-portal").containsAll(List.of("mall-mbg", "mall-security")));
        assertEquals(Set.of("mall-common"), directInternalDeps(root, "mall-mbg"));
    }

    @Test
    void mbgPackageBoundarySeparatesGeneratedArtifactsFromCustomDaos() throws Exception {
        Path root = mallRoot();
        long generatedModels;
        try (var s = Files.list(root.resolve("mall-mbg/src/main/java/com/macro/mall/model"))) {
            generatedModels = s.filter(p -> p.toString().endsWith(".java")).count();
        }
        assertTrue(generatedModels >= 150, "Expected generated POJOs in mall-mbg");
        assertTrue(Files.isRegularFile(root.resolve("mall-mbg/src/main/java/com/macro/mall/Generator.java")));
        assertTrue(Files.isRegularFile(root.resolve("mall-portal/src/main/resources/dao/PortalOrderDao.xml")));
    }

    @Test
    void portalCancelOrderApiDelaysViaMessageInsteadOfDirectCancellation() throws Exception {
        Path root = mallRoot();
        String ctrl = Files.readString(root.resolve(PORTAL_CONTROLLER));
        int idx = ctrl.indexOf("public CommonResult cancelOrder");
        assertTrue(idx > 0);
        String body = ctrl.substring(idx, ctrl.indexOf("public CommonResult", idx + 20));
        assertTrue(body.contains("sendDelayMessageCancelOrder"));
        assertFalse(body.contains("portalOrderService.cancelOrder("));
        assertTrue(Files.readString(root.resolve("mall-portal/src/main/java/com/macro/mall/portal/component/CancelOrderReceiver.java"))
                .contains("portalOrderService.cancelOrder(orderId)"));
    }

    @Test
    void literalSourceRulesSpotStatusTranslationAndGeneratedExampleUsage() throws Exception {
        Path root = mallRoot();
        String adminCtrl = Files.readString(root.resolve(ADMIN_CONTROLLER));
        assertTrue(adminCtrl.contains("status == -1"));
        assertTrue(adminCtrl.contains("status == -2"));
        assertTrue(adminCtrl.contains("status == -3"));
        String orderSvc = Files.readString(root.resolve(ORDER_SERVICE));
        assertTrue(orderSvc.contains("OmsOrderExample"));
        assertTrue(orderSvc.contains("cancelTimeOutOrder") && orderSvc.contains("cancelOrder"));
    }

    @Test
    void literalScannerMissesAliasedControllerReturnTypeOrHiddenCrossLayerCall(@TempDir Path tempDir) throws Exception {
        Path fake = tempDir.resolve("FakeController.java");
        Files.writeString(fake, "public ResponseEntity<Object> cancelOrder() { portalOrderService.cancelOrder(1L); return null; }\n");
        String src = Files.readString(fake);
        // Naive literal search for 'public CommonResult cancelOrder' misses ResponseEntity signature
        assertEquals(-1, src.indexOf("public CommonResult cancelOrder"));
        // Even though the implementation invokes direct cancellation:
        assertTrue(src.contains("portalOrderService.cancelOrder"));
    }

    @Test
    void orderInterfaceDeclaresTransactionalEvenThoughImplDoesNotRepeatIt() throws Exception {
        Path root = mallRoot();
        String iface = Files.readString(root.resolve("mall-portal/src/main/java/com/macro/mall/portal/service/OmsPortalOrderService.java"));
        String impl = Files.readString(root.resolve(ORDER_SERVICE));
        assertTrue(iface.contains("@Transactional"));
        assertFalse(impl.contains("@Transactional"));
    }
}
