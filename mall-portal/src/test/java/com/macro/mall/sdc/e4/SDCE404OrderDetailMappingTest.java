package com.macro.mall.sdc.e4;

import com.macro.mall.portal.dao.PortalOrderDao;
import com.macro.mall.portal.domain.OmsOrderDetail;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/**
 * E4-04（Issue #51）：在 H2 MYSQL 兼容模式下加载真实 PortalOrderDao.xml，
 * 验证订单主表与明细表的 LEFT JOIN、ot_ 列前缀与一对多 collection 映射。
 */
class SDCE404OrderDetailMappingTest {
    private static SqlSessionFactory factory;

    @BeforeAll
    static void initSchema() throws Exception {
        DataSource ds = new UnpooledDataSource("org.h2.Driver",
                "jdbc:h2:mem:sdc_e4_portal_order;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        try (Connection c = ds.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE oms_order (id BIGINT PRIMARY KEY, member_id BIGINT, coupon_id BIGINT, order_sn VARCHAR(64), status INT, integration INT, use_integration INT, delete_status INT, create_time TIMESTAMP)");
            s.execute("CREATE TABLE oms_order_item (id BIGINT PRIMARY KEY, order_id BIGINT, order_sn VARCHAR(64), product_id BIGINT, product_pic VARCHAR(255), product_name VARCHAR(200), product_brand VARCHAR(200), product_sn VARCHAR(64), product_price DECIMAL(10,2), product_quantity INT, product_sku_id BIGINT, product_sku_code VARCHAR(50), product_category_id BIGINT, promotion_name VARCHAR(200), promotion_amount DECIMAL(10,2), coupon_amount DECIMAL(10,2), integration_amount DECIMAL(10,2), real_amount DECIMAL(10,2), gift_integration INT, gift_growth INT, product_attr VARCHAR(500))");
            s.execute("INSERT INTO oms_order (id, member_id, coupon_id, order_sn, status, integration, use_integration, delete_status) VALUES (501, 11, 77, 'SN-501', 0, 20, 0, 0), (502, 12, NULL, 'SN-502', 1, 0, 0, 0), (503, 13, 88, 'SN-503', 0, 10, 5, 0)");
            s.execute("INSERT INTO oms_order_item (id, order_id, product_name, product_sku_id, product_sku_code, product_quantity) VALUES (9001, 501, 'Phone X', 31, 'SKU-31', 2), (9002, 501, 'Case X', 32, 'SKU-32', 1), (9003, 503, 'Headset Y', 41, 'SKU-41', 3)");
        }
        Configuration config = new Configuration(new Environment("e4-portal-orm", new JdbcTransactionFactory(), ds));
        config.setMapUnderscoreToCamelCase(true);
        for (String resource : new String[]{
                "com/macro/mall/mapper/OmsOrderMapper.xml",
                "com/macro/mall/mapper/OmsOrderItemMapper.xml",
                "dao/PortalOrderDao.xml"}) {
            try (InputStream input = Resources.getResourceAsStream(resource)) {
                new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
            }
        }
        factory = new SqlSessionFactoryBuilder().build(config);
    }

    @Test
    void detailMapsMultipleOrderItemsWithoutConfusingOrderAndItemIds() {
        try (SqlSession session = factory.openSession()) {
            OmsOrderDetail detail = session.getMapper(PortalOrderDao.class).getDetail(501L);
            assertNotNull(detail);
            assertEquals(501L, detail.getId());
            assertEquals("SN-501", detail.getOrderSn());
            assertEquals(77L, detail.getCouponId());
            assertEquals(2, detail.getOrderItemList().size());
            assertEquals(9001L, detail.getOrderItemList().get(0).getId());
            assertEquals("Phone X", detail.getOrderItemList().get(0).getProductName());
            assertEquals(31L, detail.getOrderItemList().get(0).getProductSkuId());
            assertEquals(2, detail.getOrderItemList().get(0).getProductQuantity());
            assertEquals(9002L, detail.getOrderItemList().get(1).getId());
            assertEquals("SKU-32", detail.getOrderItemList().get(1).getProductSkuCode());
        }
    }

    @Test
    void detailMapsDistinctSecondOrderIndependently() {
        try (SqlSession session = factory.openSession()) {
            OmsOrderDetail detail = session.getMapper(PortalOrderDao.class).getDetail(503L);
            assertNotNull(detail);
            assertEquals(503L, detail.getId());
            assertEquals(1, detail.getOrderItemList().size());
            assertEquals(9003L, detail.getOrderItemList().get(0).getId());
            assertEquals(41L, detail.getOrderItemList().get(0).getProductSkuId());
        }
    }

    @Test
    void detailReturnsEmptyItemListWhenLeftJoinHasNoItems() {
        try (SqlSession session = factory.openSession()) {
            OmsOrderDetail detail = session.getMapper(PortalOrderDao.class).getDetail(502L);
            assertNotNull(detail);
            assertEquals(502L, detail.getId());
            assertNotNull(detail.getOrderItemList());
            assertTrue(detail.getOrderItemList().isEmpty());
        }
    }

    @Test
    void missingOrderReturnsNull() {
        try (SqlSession session = factory.openSession()) {
            assertNull(session.getMapper(PortalOrderDao.class).getDetail(999L));
        }
    }
}
