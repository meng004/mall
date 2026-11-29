package com.macro.mall.sdc.e4;

import com.macro.mall.common.service.RedisService;
import com.macro.mall.mapper.*;
import com.macro.mall.portal.component.CancelOrderSender;
import com.macro.mall.portal.dao.PortalOrderDao;
import com.macro.mall.portal.dao.PortalOrderItemDao;
import com.macro.mall.portal.dao.SmsCouponHistoryDao;
import com.macro.mall.portal.domain.OmsOrderDetail;
import com.macro.mall.portal.service.*;
import com.macro.mall.portal.service.impl.OmsPortalOrderServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * E4-05（Issue #52）：验证 OmsPortalOrderService 接口上的 @Transactional
 * 如何经 Spring AOP 代理生效（提交 / 异常回滚），以及直接 new 实现类如何完全绕过事务管理器。
 */
class SDCE405OrderTransactionProxyTest {
    @Configuration
    @EnableTransactionManagement
    static class ProxyConfig {}

    private static AnnotationConfigApplicationContext openContext(
            PlatformTransactionManager tx, OmsOrderMapper orderMapper, PortalOrderDao portalOrderDao) {
        AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
        ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                "redis.key.orderId", "oms:orderId:",
                "redis.database", "mall"
        )));
        ctx.registerBean(PlatformTransactionManager.class, () -> tx);
        ctx.registerBean(UmsMemberService.class, () -> mock(UmsMemberService.class));
        ctx.registerBean(OmsCartItemService.class, () -> mock(OmsCartItemService.class));
        ctx.registerBean(UmsMemberReceiveAddressService.class, () -> mock(UmsMemberReceiveAddressService.class));
        ctx.registerBean(UmsMemberCouponService.class, () -> mock(UmsMemberCouponService.class));
        ctx.registerBean(UmsIntegrationConsumeSettingMapper.class, () -> mock(UmsIntegrationConsumeSettingMapper.class));
        ctx.registerBean(PmsSkuStockMapper.class, () -> mock(PmsSkuStockMapper.class));
        ctx.registerBean(SmsCouponHistoryDao.class, () -> mock(SmsCouponHistoryDao.class));
        ctx.registerBean(OmsOrderMapper.class, () -> orderMapper);
        ctx.registerBean(PortalOrderItemDao.class, () -> mock(PortalOrderItemDao.class));
        ctx.registerBean(SmsCouponHistoryMapper.class, () -> mock(SmsCouponHistoryMapper.class));
        ctx.registerBean(RedisService.class, () -> mock(RedisService.class));
        ctx.registerBean(PortalOrderDao.class, () -> portalOrderDao);
        ctx.registerBean(OmsOrderSettingMapper.class, () -> mock(OmsOrderSettingMapper.class));
        ctx.registerBean(OmsOrderItemMapper.class, () -> mock(OmsOrderItemMapper.class));
        ctx.registerBean(org.springframework.amqp.core.AmqpTemplate.class,
                () -> mock(org.springframework.amqp.core.AmqpTemplate.class));
        ctx.registerBean(CancelOrderSender.class, () -> mock(CancelOrderSender.class));
        ctx.register(ProxyConfig.class, OmsPortalOrderServiceImpl.class);
        ctx.refresh();
        return ctx;
    }

    @Test
    void springProxyCommitsWhenPaySuccessCompletes() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        OmsOrderMapper orderMapper = mock(OmsOrderMapper.class);
        PortalOrderDao portalOrderDao = mock(PortalOrderDao.class);
        OmsOrderDetail detail = new OmsOrderDetail();
        detail.setOrderItemList(List.of());
        when(portalOrderDao.getDetail(10L)).thenReturn(detail);
        when(portalOrderDao.updateSkuStock(any())).thenReturn(1);

        try (var ctx = openContext(tx, orderMapper, portalOrderDao)) {
            OmsPortalOrderService svc = ctx.getBean(OmsPortalOrderService.class);
            assertTrue(AopUtils.isAopProxy(svc), "Interface @Transactional must trigger Spring AOP proxy");
            assertEquals(1, svc.paySuccess(10L, 1));
            verify(tx).commit(any());
            verify(tx, never()).rollback(any());
        }
    }

    @Test
    void springProxyRollsBackWhenStockUpdateThrowsRuntimeException() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        OmsOrderMapper orderMapper = mock(OmsOrderMapper.class);
        PortalOrderDao portalOrderDao = mock(PortalOrderDao.class);
        OmsOrderDetail detail = new OmsOrderDetail();
        detail.setOrderItemList(List.of());
        when(portalOrderDao.getDetail(11L)).thenReturn(detail);
        when(portalOrderDao.updateSkuStock(any())).thenThrow(new IllegalStateException("stock update failed"));

        try (var ctx = openContext(tx, orderMapper, portalOrderDao)) {
            OmsPortalOrderService svc = ctx.getBean(OmsPortalOrderService.class);
            assertThrows(IllegalStateException.class, () -> svc.paySuccess(11L, 2));
            verify(tx).rollback(any());
            verify(tx, never()).commit(any());
        }
    }

    @Test
    void directImplCallBypassesProxyAndDoesNotInteractWithTransactionManager() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        OmsOrderMapper orderMapper = mock(OmsOrderMapper.class);
        PortalOrderDao portalOrderDao = mock(PortalOrderDao.class);
        OmsOrderDetail detail = new OmsOrderDetail();
        detail.setOrderItemList(List.of());
        when(portalOrderDao.getDetail(12L)).thenReturn(detail);
        when(portalOrderDao.updateSkuStock(any())).thenThrow(new IllegalStateException("no proxy"));

        OmsPortalOrderServiceImpl direct = new OmsPortalOrderServiceImpl();
        ReflectionTestUtils.setField(direct, "orderMapper", orderMapper);
        ReflectionTestUtils.setField(direct, "portalOrderDao", portalOrderDao);
        assertFalse(AopUtils.isAopProxy(direct));
        assertThrows(IllegalStateException.class, () -> direct.paySuccess(12L, 1));
        verifyNoInteractions(tx);
    }
}
